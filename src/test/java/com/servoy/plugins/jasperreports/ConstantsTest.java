package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.servoy.j2db.scripting.IConstantsObject;

/**
 * The values of these constants are part of the scripting API of the plugin (they end up in
 * solutions), so they must not change by accident.
 */
class ConstantsTest
{
	@Test
	void inputTypeValues()
	{
		assertEquals("xml", INPUT_TYPE.XML);
		assertEquals("csv", INPUT_TYPE.CSV);
		assertEquals("jrdatasource", INPUT_TYPE.JRD);
		assertEquals("JDBCdatabase", INPUT_TYPE.DB);
	}

	@Test
	void outputFormatSamples()
	{
		assertEquals("xhtml", OUTPUT_FORMAT.XHTML);
	}

	@Test
	void allConstantsClassesAreConstantsObjects()
	{
		assertTrue(IConstantsObject.class.isAssignableFrom(INPUT_TYPE.class));
		assertTrue(IConstantsObject.class.isAssignableFrom(OUTPUT_FORMAT.class));
		assertTrue(IConstantsObject.class.isAssignableFrom(EXPORTER_PARAMETERS.class));
		assertTrue(IConstantsObject.class.isAssignableFrom(JR_SVY_VIEWER_DISPLAY_MODE.class));
	}

	@Test
	void outputFormatValuesAreUnique() throws IllegalAccessException
	{
		Set<Object> seen = new HashSet<Object>();
		for (Field field : OUTPUT_FORMAT.class.getFields())
		{
			if (Modifier.isStatic(field.getModifiers()))
			{
				assertTrue(seen.add(field.get(null)), "duplicate value for OUTPUT_FORMAT." + field.getName());
			}
		}
	}
}
