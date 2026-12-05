package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mozilla.javascript.UniqueTag;
import org.mozilla.javascript.Wrapper;

import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.dataprocessing.IFoundSet;
import com.servoy.j2db.plugins.IClientPluginAccess;

import net.sf.jasperreports.engine.JRException;

class JSArgumentsUnwrapTest
{
	private final IClientPluginAccess access = mock(IClientPluginAccess.class);

	@Test
	void plainValuesPassThrough() throws JRException
	{
		assertEquals("text", JSArgumentsUnwrap.unwrapJSObject("text", access));
		assertNull(JSArgumentsUnwrap.unwrapJSObject(null, access));
	}

	@Test
	void notFoundTagBecomesNull() throws JRException
	{
		assertNull(JSArgumentsUnwrap.unwrapJSObject(UniqueTag.NOT_FOUND, access));
	}

	@Test
	void wrapperIsUnwrapped() throws JRException
	{
		Wrapper wrapper = mock(Wrapper.class);
		org.mockito.Mockito.when(wrapper.unwrap()).thenReturn("inner");
		assertEquals("inner", JSArgumentsUnwrap.unwrapJSObject(wrapper, access));
	}

	@Test
	void wrappedArrayBecomesList() throws JRException
	{
		Wrapper wrapper = mock(Wrapper.class);
		org.mockito.Mockito.when(wrapper.unwrap()).thenReturn(new Object[] { "a", "b" });
		assertEquals(Arrays.asList("a", "b"), JSArgumentsUnwrap.unwrapJSObject(wrapper, access));
	}

	@Test
	void foundSetBecomesFoundSetDataSource() throws JRException
	{
		assertInstanceOf(JRFoundSetDataSource.class, JSArgumentsUnwrap.unwrapJSObject(mock(IFoundSet.class), access));
	}

	@Test
	void dataSetBecomesDatasetDataSource() throws JRException
	{
		assertInstanceOf(DatasetDataSource.class, JSArgumentsUnwrap.unwrapJSObject(mock(IDataSet.class), access));
	}

	@Test
	@SuppressWarnings("unchecked")
	void mapValuesAreUnwrappedRecursively() throws JRException
	{
		Map<String, Object> input = new HashMap<String, Object>();
		input.put("plain", "value");
		input.put("missing", UniqueTag.NOT_FOUND);
		IDataSet dataSet = mock(IDataSet.class);
		input.put("sub", dataSet);

		Object result = JSArgumentsUnwrap.unwrapJSObject(input, access);

		Map<Object, Object> map = (Map<Object, Object>)result;
		assertEquals("value", map.get("plain"));
		assertNull(map.get("missing"));
		assertInstanceOf(DatasetDataSource.class, map.get("sub"));
		// a copy is returned, the input is left alone
		assertEquals(UniqueTag.NOT_FOUND, input.get("missing"));
		assertSame(dataSet, input.get("sub"));
	}
}
