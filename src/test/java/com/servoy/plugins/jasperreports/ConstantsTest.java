package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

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
	void outputFormatValuesAreUnique() throws IllegalAccessException
	{
		// Reflection on purpose: what is checked IS the set of public constants of OUTPUT_FORMAT, including the ones
		// added later; a hand-written list of the constants would not cover a new one.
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
