package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.plugins.IClientPluginAccess;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRField;

class DatasetDataSourceTest
{
	private IDataSet dataSet;
	private DatasetDataSource source;

	@BeforeEach
	void setUp()
	{
		dataSet = mock(IDataSet.class);
		when(dataSet.getRowCount()).thenReturn(2);
		when(dataSet.getColumnNames()).thenReturn(new String[] { "name", "amount" });
		when(dataSet.getRow(0)).thenReturn(new Object[] { "first", Integer.valueOf(10) });
		when(dataSet.getRow(1)).thenReturn(new Object[] { "second", Integer.valueOf(20) });
		source = new DatasetDataSource(mock(IClientPluginAccess.class), dataSet);
	}

	private static JRField field(String name, String valueClass)
	{
		JRField field = mock(JRField.class);
		when(field.getName()).thenReturn(name);
		when(field.getValueClassName()).thenReturn(valueClass);
		return field;
	}

	@Test
	void iteratesAllRows() throws JRException
	{
		assertTrue(source.next());
		assertTrue(source.next());
		assertFalse(source.next());
	}

	@Test
	void readsByColumnName() throws JRException
	{
		source.next();
		assertEquals("first", source.getFieldValue(field("name", "java.lang.String")));
		source.next();
		assertEquals("second", source.getFieldValue(field("name", "java.lang.String")));
	}

	@Test
	void readsByOneBasedColumnNumber() throws JRException
	{
		source.next();
		assertEquals("first", source.getFieldValue(field("1", "java.lang.String")));
	}

	@Test
	void convertsToRequestedValueClass() throws JRException
	{
		source.next();
		assertEquals(Long.valueOf(10), source.getFieldValue(field("amount", "java.lang.Long")));
		assertEquals("10", source.getFieldValue(field("amount", "java.lang.String")));
	}

	@Test
	void unknownColumnGivesNull() throws JRException
	{
		source.next();
		assertNull(source.getFieldValue(field("doesNotExist", "java.lang.String")));
	}

	@Test
	void beforeFirstRowGivesNull() throws JRException
	{
		assertNull(source.getFieldValue(field("name", "java.lang.String")));
	}

	@Test
	void moveFirstRewinds() throws JRException
	{
		source.next();
		source.next();
		source.moveFirst();
		assertTrue(source.next());
		assertEquals("first", source.getFieldValue(field("name", "java.lang.String")));
	}
}
