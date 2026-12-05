package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import org.junit.jupiter.api.Test;
import org.mozilla.javascript.NativeObject;

import com.servoy.j2db.dataprocessing.IFoundSet;
import com.servoy.j2db.dataprocessing.IRecord;
import com.servoy.j2db.plugins.IClientPluginAccess;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRField;
import net.sf.jasperreports.engine.JRRewindableDataSource;

/**
 * The Servoy data sources (foundset with related foundsets, global method fields, value conversion) and the
 * small helpers around them.
 */
class ServoyDataSourcesTest
{
	private final IClientPluginAccess access = mock(IClientPluginAccess.class);

	private static JRField field(String name, String valueClass)
	{
		JRField field = mock(JRField.class);
		when(field.getName()).thenReturn(name);
		when(field.getValueClassName()).thenReturn(valueClass);
		return field;
	}

	private static IRecord record(Object... nameValues)
	{
		IRecord record = mock(IRecord.class);
		for (int i = 0; i < nameValues.length; i += 2)
		{
			when(record.getValue((String)nameValues[i])).thenReturn(nameValues[i + 1]);
		}
		return record;
	}

	private static IFoundSet foundSet(IRecord... records)
	{
		IFoundSet foundSet = mock(IFoundSet.class);
		when(Integer.valueOf(foundSet.getSize())).thenReturn(Integer.valueOf(records.length));
		for (int i = 0; i < records.length; i++)
		{
			when(foundSet.getRecord(i)).thenReturn(records[i]);
		}
		return foundSet;
	}

	@Test
	@SuppressWarnings("deprecation")
	void foundSetIteratesRelatedRecordsDepthFirst() throws Exception
	{
		IRecord detail1 = record("product", "p1");
		IRecord detail2 = record("product", "p2");
		IFoundSet details = foundSet(detail1, detail2);
		IRecord order = record("name", "order1");
		when(order.getRelatedFoundSet("orders_to_details", null)).thenReturn(details);
		IRecord empty = record("name", "order2");
		IFoundSet noDetails = foundSet();
		when(empty.getRelatedFoundSet("orders_to_details", null)).thenReturn(noDetails);
		JRFoundSetDataSource ds = new JRFoundSetDataSource(access, foundSet(order, empty));

		// first main record, and with it the first related record
		assertTrue(ds.next());
		assertEquals("order1", ds.getFieldValue(field("name", "java.lang.String")));
		assertEquals("p1", ds.getFieldValue(field("orders_to_details.product", "java.lang.String")));
		// the deepest (related) foundset is advanced first
		assertTrue(ds.next());
		assertEquals("p2", ds.getFieldValue(field("orders_to_details.product", "java.lang.String")));
		// related foundset done: back to the next main record, which has no related records
		assertTrue(ds.next());
		assertEquals("order2", ds.getFieldValue(field("name", "java.lang.String")));
		assertNull(ds.getFieldValue(field("orders_to_details.product", "java.lang.String")));
		assertFalse(ds.next());

		ds.moveFirst();
		assertTrue(ds.next());
		assertEquals("order1", ds.getFieldValue(field("name", "java.lang.String")));
	}

	@Test
	@SuppressWarnings("deprecation")
	void foundSetMissingRelationAndGlobals() throws Exception
	{
		IRecord order = record("name", "order1", "globals.company", "Servoy");
		when(order.getRelatedFoundSet(any(String.class), isNull())).thenReturn(null);
		JRFoundSetDataSource ds = new JRFoundSetDataSource(access, foundSet(order));
		// before next() there is no current record
		assertNull(ds.getFieldValue(field("name", "java.lang.String")));
		assertTrue(ds.next());
		assertNull(ds.getFieldValue(field("unknown_relation.x", "java.lang.String")));
		// globals are never related fields, even though they contain a dot
		assertEquals("Servoy", ds.getFieldValue(field("globals.company", "java.lang.String")));
	}

	@Test
	void relatedDataSourceForSubreports() throws Exception
	{
		IRecord detail = record("product", "p1");
		IRecord order = record("name", "order1");
		IFoundSet details = foundSet(detail);
		when(order.getRelatedFoundSet("orders_to_details")).thenReturn(details);
		JRFoundSetDataSource ds = new JRFoundSetDataSource(access, foundSet(order));
		ds.next();
		JRFoundSetDataSource related = ds.createRelatedJRDataSource("orders_to_details");
		assertTrue(related.next());
		assertEquals("p1", related.getFieldValue(field("product", "java.lang.String")));

		assertInstanceOf(JRFoundSetDataSource.class, JasperReportsDataSource.createRelatedJRDataSource(ds, "orders_to_details"));
		assertNull(JasperReportsDataSource.createRelatedJRDataSource(new DatasetDataSource(access, TestSupport.dataSet()), "x"));

		// rewinding gives the same data source back, at its start
		JRRewindableDataSource rewound = JasperReportsDataSource.rewindJRDataSource(related);
		assertSame(related, rewound);
		assertTrue(rewound.next());
		assertSame(related, JasperReportsResourceLoader.rewindServoyDataSource(related));
	}

	@Test
	void fieldWithBracesCallsGlobalMethod() throws Exception
	{
		when(access.executeMethod(isNull(), eq("globals.label"), any(Object[].class), eq(false))).thenAnswer(inv -> {
			Object[] args = inv.getArgument(2);
			return "label:" + args[0] + "/" + args[1];
		});
		DatasetDataSource ds = new DatasetDataSource(access, TestSupport.dataSet());
		ds.next();
		assertEquals("label:first/10", ds.getFieldValue(field("globals.label(name, amount)", "java.lang.String")));
	}

	@Test
	void globalMethodFailureBecomesJRException() throws Exception
	{
		when(access.executeMethod(isNull(), any(String.class), any(Object[].class), eq(false))).thenThrow(new IllegalStateException("boom"));
		DatasetDataSource ds = new DatasetDataSource(access, TestSupport.dataSet());
		ds.next();
		JRException e = assertThrows(JRException.class, () -> ds.getFieldValue(field("globals.fail()", "java.lang.String")));
		assertInstanceOf(IllegalStateException.class, e.getCause());
	}

	@Test
	void valuesAreConvertedToTheFieldClass() throws Exception
	{
		DatasetDataSource ds = new DatasetDataSource(access, TestSupport.dataSet());
		ds.next();
		// amount is the String "10" in the data set
		assertEquals(Boolean.TRUE, ds.getFieldValue(field("amount", "java.lang.Boolean")));
		assertEquals(Byte.valueOf((byte)10), ds.getFieldValue(field("amount", "java.lang.Byte")));
		assertEquals(Double.valueOf(10), ds.getFieldValue(field("amount", "java.lang.Double")));
		assertEquals(Float.valueOf(10), ds.getFieldValue(field("amount", "java.lang.Float")));
		assertEquals(Integer.valueOf(10), ds.getFieldValue(field("amount", "java.lang.Integer")));
		assertEquals(Long.valueOf(10), ds.getFieldValue(field("amount", "java.lang.Long")));
		assertEquals(Short.valueOf((short)10), ds.getFieldValue(field("amount", "java.lang.Short")));
		assertEquals("10", ds.getFieldValue(field("amount", "java.lang.Object")));
	}

	@Test
	void numbersAreConvertedToByteAndShort() throws Exception
	{
		when(access.executeMethod(isNull(), eq("globals.number"), any(Object[].class), eq(false))).thenReturn(Double.valueOf(7.9));
		DatasetDataSource ds = new DatasetDataSource(access, TestSupport.dataSet());
		ds.next();
		assertEquals(Byte.valueOf((byte)7), ds.getFieldValue(field("globals.number()", "java.lang.Byte")));
		assertEquals(Short.valueOf((short)7), ds.getFieldValue(field("globals.number()", "java.lang.Short")));
		assertEquals("7.9", ds.getFieldValue(field("globals.number()", "java.lang.String")));
	}

	@Test
	void scriptableObjectBecomesMap() throws Exception
	{
		NativeObject object = new NativeObject();
		object.put("title", object, "My title");
		object.put("count", object, Integer.valueOf(3));
		@SuppressWarnings("unchecked")
		Map<Object, Object> map = (Map<Object, Object>)JSArgumentsUnwrap.unwrapJSObject(object, access);
		assertEquals("My title", map.get("title"));
		assertEquals(Integer.valueOf(3), map.get("count"));
	}

	@Test
	void i18nWithLocaleString()
	{
		ResourceBundle bundle = new ListResourceBundle()
		{
			@Override
			protected Object[][] getContents()
			{
				return new Object[0][];
			}
		};
		when(access.getResourceBundle(any())).thenReturn(bundle);

		Map<String, Object> params = JasperReportsI18NHandler.appendI18N(new HashMap<String, Object>(), false, access, "nl");
		assertEquals(new Locale("nl"), params.get("REPORT_LOCALE"));
		assertSame(bundle, params.get("REPORT_RESOURCE_BUNDLE"));
		assertEquals(new Locale("en", "US"), JasperReportsI18NHandler.appendI18N(new HashMap<String, Object>(), false, access, "en_US").get("REPORT_LOCALE"));
		assertEquals(new Locale("en", "US", "_x_y"), JasperReportsI18NHandler.appendI18N(new HashMap<String, Object>(), false, access, "en_US_x_y").get("REPORT_LOCALE"));
	}

	@Test
	void i18nFallsBackToClientOrDefaultLocale()
	{
		when(Integer.valueOf(access.getReleaseNumber())).thenReturn(Integer.valueOf(5000));
		when(access.getLocale()).thenReturn(Locale.GERMAN);
		assertEquals(Locale.GERMAN, JasperReportsI18NHandler.appendI18N(new HashMap<String, Object>(), false, access, null).get("REPORT_LOCALE"));

		// very old clients: the JVM default locale
		when(Integer.valueOf(access.getReleaseNumber())).thenReturn(Integer.valueOf(3000));
		assertEquals(Locale.getDefault(), JasperReportsI18NHandler.appendI18N(new HashMap<String, Object>(), true, access, "").get("REPORT_LOCALE"));

		// an explicit REPORT_LOCALE parameter is kept
		Map<String, Object> params = new HashMap<String, Object>();
		params.put("REPORT_LOCALE", Locale.FRENCH);
		assertEquals(Locale.FRENCH, JasperReportsI18NHandler.appendI18N(params, false, access, null).get("REPORT_LOCALE"));
	}
}
