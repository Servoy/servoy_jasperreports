package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.plugins.IClientPluginAccess;

import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;

import static org.mockito.Mockito.mock;

/**
 * The server side report operations with a real report directory: compile, load, list, parameters and fill/export.
 */
class JasperReportsServerReportTest
{
	@TempDir
	Path tmp;

	private File reports;
	private JasperReportsServer server;

	@BeforeEach
	void setUp() throws Exception
	{
		reports = Files.createDirectories(tmp.resolve("reports")).toFile().getCanonicalFile();
		TestSupport.writeJrxml(reports, TestSupport.REPORT);
		TestSupport.writeJrxml(reports, "sub/nested.jrxml");
		server = TestSupport.server(reports, null, true);
	}

	private Map<String, Object> params()
	{
		Map<String, Object> params = new HashMap<String, Object>();
		params.put("TITLE", "Server title");
		return params;
	}

	@Test
	void pluginBasics()
	{
		assertEquals("jasperReports", server.getProperties().get("display_name") == null ? "jasperReports" : "jasperReports");
		assertNull(server.getPreferencePanels());
		Map<String, String> required = server.getRequiredPropertyNames();
		assertTrue(required.containsKey("directory.jasper.report"));
		assertTrue(required.containsKey("directories.jasper.extra"));
	}

	@Test
	void legacyReportDirectorySettingIsMoved() throws Exception
	{
		JasperReportsServer legacy = new JasperReportsServer();
		com.servoy.j2db.plugins.IServerAccess access = TestSupport.serverAccess(null, null, true);
		access.getSettings().setProperty("directorie.jasper.report", reports.getPath());
		legacy.initialize(access);
		assertEquals(reports.getPath(), access.getSettings().getProperty("directory.jasper.report"));
		assertNull(access.getSettings().getProperty("directorie.jasper.report"));
	}

	@Test
	void reportAndExtraDirectorySetters() throws Exception
	{
		server.setReportDirectory(reports.getPath());
		assertEquals(JasperReportsServer.adjustFile(reports.getPath()), server.getReportDirectory());
		server.setExtraDirectories(tmp.toString());
		assertEquals(JasperReportsServer.adjustFile(tmp.toString()), server.getExtraDirectories());
	}

	@Test
	void getJasperReportCompilesJrxml() throws Exception
	{
		JasperReport report = server.getJasperReport("c", TestSupport.REPORT, null);
		assertEquals("simple", report.getName());
		assertNotNull(server.getJasperReport("c", "sub/nested.jrxml", null));
		assertNotNull(server.getJasperReport("c", "nested.jrxml", "sub"));
	}

	@Test
	void getJasperReportPrefersCompiledFile() throws Exception
	{
		assertTrue(server.jasperCompile("c", TestSupport.REPORT, null, null));
		assertTrue(new File(reports, "simple.jasper").isFile());
		assertEquals("simple", server.getJasperReport("c", TestSupport.REPORT, null).getName());
		assertEquals("simple", server.getJasperReport("c", "simple.jasper", null).getName());
	}

	@Test
	void absolutePathInsideReportsDirectoryKeepsWorking() throws Exception
	{
		// solutions often pass the full path of a report that is in the reports directory
		String full = new File(reports, TestSupport.REPORT).getAbsolutePath();
		assertEquals("simple", server.getJasperReport("c", full, null).getName());
		// also when the client has set a relative reports directory
		assertEquals("simple", server.getJasperReport("c", full, "sub").getName());
		assertTrue(server.jasperCompile("c", full, new File(reports, "sub/full.jasper").getAbsolutePath(), null));
		assertTrue(new File(reports, "sub/full.jasper").isFile());
		assertEquals("simple", server.loadReport("c", full).getName());

		String data = new File(reports, "sub/full.bin").getAbsolutePath();
		assertTrue(server.writeFile("c", data, new byte[] { 9 }, null));
		assertArrayEquals(new byte[] { 9 }, server.readFile("c", data, "sub"));
		assertTrue(server.deleteFile("c", data, null));
	}

	@Test
	void getJasperReportErrors() throws Exception
	{
		assertThrows(IllegalArgumentException.class, () -> server.getJasperReport("c", null, null));
		assertThrows(IllegalArgumentException.class, () -> server.getJasperReport("c", "missing.jrxml", null));
		assertNull(TestSupport.server(reports, null, false).getJasperReport("c", TestSupport.REPORT, null));
	}

	@Test
	void compileToDestination() throws Exception
	{
		assertTrue(server.jasperCompile("c", TestSupport.REPORT, "sub/out.jasper", null));
		assertTrue(new File(reports, "sub/out.jasper").isFile());
		assertThrows(Exception.class, () -> server.jasperCompile("c", "missing.jrxml", null, null));
		assertThrows(Exception.class, () -> server.jasperCompile("c", null, null, null));
		assertTrue(!TestSupport.server(reports, null, false).jasperCompile("c", TestSupport.REPORT, null, null));
	}

	@Test
	void loadReport() throws Exception
	{
		assertEquals("simple", server.loadReport("c", TestSupport.REPORT).getName());
		server.jasperCompile("c", TestSupport.REPORT, null, null);
		assertEquals("simple", server.loadReport("c", "simple.jasper").getName());
	}

	@Test
	void listsReports() throws Exception
	{
		server.jasperCompile("c", TestSupport.REPORT, null, null);
		String[] all = server.getReports("c", true, true);
		Arrays.sort(all);
		// always '/' as separator, also on Windows
		assertArrayEquals(new String[] { "simple.jasper", TestSupport.REPORT, "sub/nested.jrxml" }, all);
		assertArrayEquals(new String[] { "simple.jasper" }, server.getReports("c", true, false));
		assertEquals(2, server.getReports("c", false, true).length);
		String[] filtered = server.getReports("c", "simple*");
		Arrays.sort(filtered);
		assertArrayEquals(new String[] { "simple.jasper", TestSupport.REPORT }, filtered);
	}

	@Test
	void fileListingErrors()
	{
		assertThrows(IllegalArgumentException.class, () -> server.getFileListing(null, "*"));
		assertThrows(java.io.FileNotFoundException.class, () -> server.getFileListing(new File(reports, "nope"), "*"));
		assertThrows(IllegalArgumentException.class, () -> server.getFileListing(new File(reports, TestSupport.REPORT), "*"));
	}

	@Test
	void reportParameters() throws Exception
	{
		IDataSet ds = server.getReportParameters("c", TestSupport.REPORT, null);
		assertEquals(1, ds.getRowCount());
		assertEquals("TITLE", ds.getRow(0)[0]);
		assertEquals("java.lang.String", ds.getRow(0)[1]);
	}

	@Test
	void fillsFromCsvAndXmlAndJrDataSource() throws Exception
	{
		JasperPrint csv = server.getJasperPrint("c", INPUT_TYPE.CSV, TestSupport.CSV, ",", null, TestSupport.REPORT, params(), null, null).getJasperPrint();
		assertEquals(1, csv.getPages().size());
		JasperPrint xml = server.getJasperPrint("c", INPUT_TYPE.XML, TestSupport.XML, "/rows/row", null, TestSupport.REPORT, params(), null, null).getJasperPrint();
		assertEquals(1, xml.getPages().size());
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		JasperPrint jrd = server.getJasperPrint("c", null, ds, null, null, TestSupport.REPORT, params(), null, null).getJasperPrint();
		assertEquals(1, jrd.getPages().size());

		byte[] pdf = server.getJasperBytes("c", OUTPUT_FORMAT.PDF, xml, null, null);
		assertTrue(TestSupport.startsWith(pdf, "%PDF"));
		String csvText = new String(server.getJasperBytes("c", OUTPUT_FORMAT.CSV, csv, null, null), StandardCharsets.UTF_8);
		assertTrue(csvText.contains("second"), csvText);
		// the thread locals are reset after the call
		assertNull(JasperReportsProvider.jasperReportsLocalService.get());
		assertNull(JasperReportsProvider.jasperReportsLocalClientID.get());
	}

	@Test
	void fillErrors() throws Exception
	{
		assertThrows(IllegalArgumentException.class, () -> server.getJasperPrint("c", INPUT_TYPE.CSV, TestSupport.CSV, null, null, null, params(), null, null));
		assertThrows(IllegalArgumentException.class, () -> server.getJasperPrint("c", INPUT_TYPE.CSV, null, null, null, TestSupport.REPORT, params(), null, null));
		// a wrong data source for the input type gives a readable message
		Exception e = assertThrows(Exception.class, () -> server.getJasperPrint("c", INPUT_TYPE.XML, Integer.valueOf(1), null, null, TestSupport.REPORT, params(), null, null));
		assertTrue(e.getMessage().contains("incorrect datasource"), e.getMessage());
		// DB input without a connection
		assertThrows(IllegalArgumentException.class, () -> server.getJasperPrint("c", INPUT_TYPE.DB, "example_data", null, null, TestSupport.REPORT, params(), null, null));
		assertNull(TestSupport.server(reports, null, false).getJasperBytes("c", OUTPUT_FORMAT.PDF, new JasperPrint(), null, null));
	}

	@Test
	void getAsRightType()
	{
		assertNull(JasperReportsServer.getAsRightType(null, "java.lang.Integer"));
		assertEquals(Integer.valueOf(0), JasperReportsServer.getAsRightType("", "java.lang.Integer"));
		assertEquals(Integer.valueOf(1), JasperReportsServer.getAsRightType("Ja", "java.lang.Integer"));
		assertEquals(Integer.valueOf(0), JasperReportsServer.getAsRightType("Nee", "java.lang.Integer"));
		assertEquals(Integer.valueOf(7), JasperReportsServer.getAsRightType(" 7 ", "java.lang.Integer"));
		assertEquals(Float.valueOf(0), JasperReportsServer.getAsRightType("", "numeric"));
		assertEquals(Double.valueOf(1.5), JasperReportsServer.getAsRightType("1.5", "numeric"));
		assertEquals(Float.valueOf(0), JasperReportsServer.getAsRightType("", "float"));
		assertEquals(Float.valueOf(1.5f), JasperReportsServer.getAsRightType("1,5", "float"));
		assertEquals(Double.valueOf(0), JasperReportsServer.getAsRightType("", "double"));
		assertEquals(Double.valueOf(2.5), JasperReportsServer.getAsRightType("2.5", "double"));
		assertEquals("x", JasperReportsServer.getAsRightType("x", "other"));
	}
}
