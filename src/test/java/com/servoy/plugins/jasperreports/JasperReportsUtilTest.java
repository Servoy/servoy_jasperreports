package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class JasperReportsUtilTest
{
	@Test
	void nullAndEmptyReturnNull()
	{
		assertNull(JasperReportsUtil.StringToArrayList(null));
		assertNull(JasperReportsUtil.StringToArrayList(""));
	}

	@Test
	void splitsOnCommaAndTrims()
	{
		assertEquals(Arrays.asList("a", "b", "c"), JasperReportsUtil.StringToArrayList(" a , b,c "));
	}

	@Test
	void skipsEmptyEntries()
	{
		assertEquals(Arrays.asList("a", "b"), JasperReportsUtil.StringToArrayList("a,, ,b,"));
	}

	@Test
	void singleValue()
	{
		assertEquals(Arrays.asList("dir/one"), JasperReportsUtil.StringToArrayList("dir/one"));
	}
}
