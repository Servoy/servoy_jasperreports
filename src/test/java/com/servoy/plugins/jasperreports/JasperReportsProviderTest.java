package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.dataprocessing.IDatabaseManager;
import com.servoy.j2db.plugins.IClientPluginAccess;
import com.servoy.j2db.plugins.IPluginManager;

/**
 * The scripting API (plugins.jasperReports) on top of a real JasperReportsServer, with a mocked client.
 * Viewing and printing need a GUI and are not covered here.
 */
class JasperReportsProviderTest
{
	@TempDir
	Path tmp;

	private File reports;
	private File out;
	private JasperReportsServer server;
	private IClientPluginAccess client;
	private JasperReportsPlugin plugin;
	private JasperReportsProvider provider;

	@BeforeEach
	void setUp() throws Exception
	{
		reports = Files.createDirectories(tmp.resolve("reports")).toFile().getCanonicalFile();
		Files.createDirectories(reports.toPath().resolve("sub"));
		out = Files.createDirectories(tmp.resolve("out")).toFile();
		TestSupport.writeJrxml(reports, TestSupport.REPORT);
		server = TestSupport.server(reports, null, true);
		client = client(IClientPluginAccess.HEADLESS_CLIENT);
		plugin = new JasperReportsPlugin();
		plugin.initialize(client);
		provider = (JasperReportsProvider)plugin.getScriptObject();
	}

	private IClientPluginAccess client(int applicationType) throws Exception
	{
		IClientPluginAccess access = mock(IClientPluginAccess.class);
		when(access.getServerService("servoy.IJasperReportService")).thenReturn(server);
		when(access.getClientID()).thenReturn("client-1");
		when(Integer.valueOf(access.getApplicationType())).thenReturn(Integer.valueOf(applicationType));
		when(Integer.valueOf(access.getReleaseNumber())).thenReturn(Integer.valueOf(5000));
		when(access.getLocale()).thenReturn(Locale.ENGLISH);
		when(access.getResourceBundle(any())).thenReturn(new ListResourceBundle()
		{
			@Override
			protected Object[][] getContents()
			{
				return new Object[0][];
			}
		});
		IPluginManager pluginManager = mock(IPluginManager.class);
		when(pluginManager.getClassLoader()).thenReturn(getClass().getClassLoader());
		when(access.getPluginManager()).thenReturn(pluginManager);
		IDatabaseManager databaseManager = mock(IDatabaseManager.class);
		when(databaseManager.getSwitchedToServerName(anyString())).thenAnswer(inv -> inv.getArgument(0));
		when(access.getDatabaseManager()).thenReturn(databaseManager);
		return access;
	}

	private JasperReportsProvider providerFor(int applicationType) throws Exception
	{
		JasperReportsPlugin p = new JasperReportsPlugin();
		p.initialize(client(applicationType));
		return (JasperReportsProvider)p.getScriptObject();
	}

	private static Map<String, Object> params()
	{
		Map<String, Object> params = new HashMap<String, Object>();
		params.put("TITLE", "Provider title");
		return params;
	}

	private File outFile(String name)
	{
		return new File(out, name);
	}

	@Test
	void pluginBasics()
	{
		assertEquals("jasperReports", plugin.getName());
		assertEquals("jasperReports", plugin.getProperties().get("display_name") == null ? plugin.getName() : plugin.getName());
		assertNotNull(plugin.getImage());
		assertNull(plugin.getPreferencePanels());
		assertSame(provider, plugin.getScriptObject());
		assertSame(server, plugin.connectJasperService());
		assertEquals(JasperReportsServer.adjustFile(reports.getPath()), plugin.getJasperReportsDirectory());
		assertNull(plugin.getJasperExtraDirectories());
		assertArrayEquals(new Class[] { INPUT_TYPE.class, OUTPUT_FORMAT.class }, provider.getAllReturnedTypes());
	}

	@Test
	void pluginWithoutServerService() throws Exception
	{
		IClientPluginAccess access = mock(IClientPluginAccess.class);
		when(access.getServerService(anyString())).thenThrow(new RuntimeException("no server"));
		JasperReportsPlugin p = new JasperReportsPlugin();
		p.initialize(access);
		assertThrows(RuntimeException.class, () -> p.connectJasperService());
		p.unload();
	}

	@Test
	void headlessCsvToPdfFile() throws Exception
	{
		File pdf = outFile("csv.pdf");
		byte[] bytes = provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, pdf.getPath(), OUTPUT_FORMAT.PDF, params());
		assertTrue(TestSupport.startsWith(bytes, "%PDF"));
		assertArrayEquals(bytes, Files.readAllBytes(pdf.toPath()));
		// the thread locals are cleared after the run
		assertNull(JasperReportsProvider.jasperReportsLocalService.get());
	}

	@Test
	void headlessXmlToCsvWithLocale() throws Exception
	{
		File csv = outFile("xml.csv");
		byte[] bytes = provider.js_runReport(INPUT_TYPE.XML, TestSupport.XML, "/rows/row", TestSupport.REPORT, csv.getPath(), OUTPUT_FORMAT.CSV, params(), "nl_NL");
		String text = new String(bytes, StandardCharsets.UTF_8);
		assertTrue(text.contains("Provider title") && text.contains("second"), text);
	}

	@Test
	void headlessDataSetSourceRunsOnClient() throws Exception
	{
		IDataSet dataSet = TestSupport.dataSet();
		File xlsx = outFile("ds.xlsx");
		byte[] bytes = provider.js_runReport(INPUT_TYPE.JRD, dataSet, null, TestSupport.REPORT, xlsx.getPath(), OUTPUT_FORMAT.XLSX, params(), null);
		assertTrue(TestSupport.startsWith(bytes, "PK"));
		// legacy signature without input type
		byte[] legacy = provider.js_runReport(dataSet, TestSupport.REPORT, outFile("ds.pdf").getPath(), OUTPUT_FORMAT.PDF, params());
		assertTrue(TestSupport.startsWith(legacy, "%PDF"));
	}

	@Test
	void headlessViewBecomesPdfAndNeedsAnOutputFile() throws Exception
	{
		byte[] bytes = provider.js_runReport(TestSupport.dataSet(), TestSupport.REPORT, outFile("view.pdf").getPath(), OUTPUT_FORMAT.VIEW, params(), null, Boolean.FALSE);
		assertTrue(TestSupport.startsWith(bytes, "%PDF"));
		assertThrows(Exception.class, () -> provider.js_runReport(TestSupport.dataSet(), TestSupport.REPORT, null, OUTPUT_FORMAT.PDF, params()));
	}

	@Test
	void outputOptionsMapAndExporterParameters() throws Exception
	{
		Map<String, Object> options = new HashMap<String, Object>();
		options.put("FILENAME", outFile("map.pdf").getPath());
		Map<String, Object> p = params();
		p.put(EXPORTER_PARAMETERS.PAGE_INDEX, Double.valueOf(0));
		p.put(EXPORTER_PARAMETERS.OFFSET_X, Double.valueOf(0));
		p.put(EXPORTER_PARAMETERS.OFFSET_Y, Double.valueOf(0));
		p.put(EXPORTER_PARAMETERS.START_PAGE_INDEX, Double.valueOf(0));
		p.put(EXPORTER_PARAMETERS.END_PAGE_INDEX, Double.valueOf(0));
		p.put("EXPORTER_PARAMETER:net.sf.jasperreports.export.pdf.metadata.author", "tester");
		byte[] bytes = provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, options, OUTPUT_FORMAT.PDF, p, null, Boolean.FALSE);
		assertTrue(TestSupport.startsWith(bytes, "%PDF"));
		assertTrue(outFile("map.pdf").isFile());
	}

	@Test
	void smartClientExportsOnServerAndHtmlOnClient() throws Exception
	{
		JasperReportsProvider smart = providerFor(IClientPluginAccess.CLIENT);
		byte[] pdf = smart.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, outFile("smart.pdf").getPath(), OUTPUT_FORMAT.PDF, params());
		assertTrue(TestSupport.startsWith(pdf, "%PDF"));
		byte[] html = smart.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, outFile("smart.html").getPath(), OUTPUT_FORMAT.HTML, params());
		assertTrue(new String(html, StandardCharsets.UTF_8).contains("<html"));
		// no output options: only the bytes are returned
		assertNotNull(smart.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, null, OUTPUT_FORMAT.CSV, params()));
	}

	@Test
	void webClientServesTheResult() throws Exception
	{
		JasperReportsProvider web = providerFor(IClientPluginAccess.NG_CLIENT);
		for (String format : new String[] { OUTPUT_FORMAT.PDF, OUTPUT_FORMAT.VIEW, OUTPUT_FORMAT.CSV, OUTPUT_FORMAT.CSV_METADATA, OUTPUT_FORMAT.DOCX,
			OUTPUT_FORMAT.XLSX, OUTPUT_FORMAT.EXCEL, OUTPUT_FORMAT.HTML, OUTPUT_FORMAT.ODS, OUTPUT_FORMAT.ODT, OUTPUT_FORMAT.RTF, OUTPUT_FORMAT.TXT,
			OUTPUT_FORMAT.XHTML, OUTPUT_FORMAT.XLS, OUTPUT_FORMAT.XLS_1_SHEET, OUTPUT_FORMAT.XML, OUTPUT_FORMAT.JSON_METADATA })
		{
			// serveResource/showURL are not on the mocked client; the plugin logs that and still returns the bytes
			assertNotNull(web.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, null, format, params()), format);
		}
		byte[] saved = web.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, outFile("web.pdf").getPath(), OUTPUT_FORMAT.PDF, params());
		assertArrayEquals(saved, Files.readAllBytes(outFile("web.pdf").toPath()));
		assertThrows(Exception.class, () -> web.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, null, OUTPUT_FORMAT.JRPRINT, params()));
	}

	@Test
	void jasperPrintForBeanAndMerge() throws Exception
	{
		byte[] jp1 = provider.js_runReport(TestSupport.dataSet(), TestSupport.REPORT, outFile("1.jrprint").getPath(), OUTPUT_FORMAT.JRPRINT, params());
		byte[] jp2 = provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, outFile("2.jrprint").getPath(), OUTPUT_FORMAT.JRPRINT, params());
		ArrayList<Object> list = new ArrayList<Object>();
		list.add(jp1);
		list.add(jp2);
		byte[] merged = (byte[])provider.js_mergeJasperPrint(list, "landscape", OUTPUT_FORMAT.PDF, outFile("merged.pdf").getPath(), null);
		assertTrue(TestSupport.startsWith(merged, "%PDF"));
		assertNotNull(provider.js_mergeJasperPrint(list, "portrait", OUTPUT_FORMAT.XLSX, outFile("merged.xlsx").getPath(), null));
		assertThrows(Exception.class, () -> provider.js_mergeJasperPrint(new ArrayList<Object>(), "portrait", OUTPUT_FORMAT.PDF, null, null));
	}

	@Test
	void runReportErrors() throws Exception
	{
		assertThrows(Exception.class, () -> provider.js_runReport(INPUT_TYPE.CSV, null, ",", TestSupport.REPORT, null, OUTPUT_FORMAT.PDF, params()));
		// input type JRD needs a JRDataSource
		assertThrows(Exception.class, () -> provider.js_runReport(INPUT_TYPE.JRD, "text", null, TestSupport.REPORT, outFile("x.pdf").getPath(), OUTPUT_FORMAT.PDF, params()));
		// DB needs a server name
		assertThrows(Exception.class, () -> provider.js_runReport(INPUT_TYPE.DB, TestSupport.dataSet(), null, TestSupport.REPORT, outFile("x.pdf").getPath(), OUTPUT_FORMAT.PDF, params()));
		// unsupported legacy data source
		assertThrows(Exception.class, () -> provider.js_runReport(Integer.valueOf(1), TestSupport.REPORT, outFile("x.pdf").getPath(), OUTPUT_FORMAT.PDF, params()));
		// a report outside the reports directory
		assertThrows(Exception.class, () -> provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", "../x.jrxml", outFile("x.pdf").getPath(), OUTPUT_FORMAT.PDF, params()));
	}

	@Test
	void deprecatedJasperReportStillWorks() throws Exception
	{
		IDataSet dataSet = TestSupport.dataSet();
		// dbalias is a String parameter; a non-String data source goes through runReport directly
		byte[] bytes = provider.js_runReport(dataSet, TestSupport.REPORT, outFile("legacy.pdf").getPath(), OUTPUT_FORMAT.PDF, params(), null);
		assertTrue(TestSupport.startsWith(bytes, "%PDF"));
	}

	@Test
	void compileWriteReadDeleteAndList() throws Exception
	{
		assertTrue(provider.js_compileReport(TestSupport.REPORT));
		assertTrue(provider.js_jasperCompile(TestSupport.REPORT));
		assertTrue(provider.js_jasperCompile(TestSupport.REPORT, true));
		assertTrue(provider.js_compileReport(TestSupport.REPORT, "sub/copy.jasper"));
		assertThrows(Exception.class, () -> provider.js_compileReport("../outside.jrxml"));

		assertTrue(provider.js_writeFileToReportsDir("sub/data.bin", new byte[] { 1, 2, 3 }));
		assertTrue(provider.js_writeFile("sub/data2.bin", new byte[] { 4 }));
		assertArrayEquals(new byte[] { 1, 2, 3 }, provider.js_readFileFromReportsDir("sub/data.bin"));
		assertArrayEquals(new byte[] { 4 }, provider.js_readFile("sub/data2.bin"));
		assertThrows(Exception.class, () -> provider.js_readFileFromReportsDir("../reports_evil/x"));
		assertFalse(provider.js_writeFileToReportsDir("../evil.bin", new byte[] { 1 }));
		assertTrue(provider.js_deleteFileFromReportsDir("sub/data.bin"));
		assertFalse(provider.js_deleteFileFromReportsDir("sub/data.bin"));

		// simple.jrxml, simple.jasper and sub/copy.jasper
		assertEquals(3, provider.js_getReports().length);
		assertEquals(2, provider.js_getReports("COMPILED").length);
		assertEquals(1, provider.js_getReports("NONCOMPILED").length);
		assertEquals(2, provider.js_getReports("simple*").length);

		IDataSet parameters = provider.js_getReportParameters(TestSupport.REPORT);
		assertEquals("TITLE", parameters.getRow(0)[0]);
		assertThrows(Exception.class, () -> provider.js_getReportParameters("missing.jrxml"));
	}

	@Test
	void directoriesAndProperties() throws Exception
	{
		assertEquals(JasperReportsServer.adjustFile(reports.getPath()), provider.js_getReportDirectory());
		assertTrue(provider.js_getReportDirectory().indexOf('\\') < 0, provider.js_getReportDirectory());
		provider.js_setReportDirectory("ignored");
		provider.js_setRelativeReportsDirectory("sub");
		assertEquals("sub", provider.js_getRelativeReportsDirectory());
		assertEquals(JasperReportsServer.adjustFile(new File(reports, "sub").getPath()), plugin.getJasperReportsDirectory());
		assertThrows(SecurityException.class, () -> provider.js_setRelativeReportsDirectory("../outside"));

		assertThrows(Exception.class, () -> provider.js_setRelativeExtraDirectories("a"));
		assertEquals("", provider.js_getRelativeExtraDirectories());
		assertNull(provider.js_getExtraDirectories());

		provider.js_setViewerTitle("Title");
		assertEquals("Title", provider.js_getViewerTitle());
		provider.js_setViewerIconURL("icon.png");
		assertEquals("icon.png", provider.js_getViewerIconURL());
		provider.js_setViewerExportFormats(new String[] { OUTPUT_FORMAT.PDF });
		assertArrayEquals(new String[] { OUTPUT_FORMAT.PDF }, provider.js_getViewerExportFormats());
		provider.js_setPluginVersion("x");
		assertTrue(provider.js_getPluginVersion().contains("javaflow"));
		assertEquals("client-1", provider.getPluginClientID());
		assertTrue(JasperReportsProvider.getBytes("x").length > 0);
	}

	@Test
	void extraDirectoriesPerClient() throws Exception
	{
		File extra = Files.createDirectories(tmp.resolve("extra")).toFile().getCanonicalFile();
		Files.createDirectories(extra.toPath().resolve("img"));
		server.setExtraDirectories(extra.getPath());
		provider.js_setRelativeExtraDirectories("img");
		assertEquals("img", provider.js_getRelativeExtraDirectories());
		assertEquals(JasperReportsServer.adjustFile(new File(extra, "img").getPath()), plugin.getJasperExtraDirectories());
		provider.js_setExtraDirectories("img");
		// the extra directory is passed on to the report run
		byte[] bytes = provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, outFile("extra.pdf").getPath(), OUTPUT_FORMAT.PDF, params());
		assertTrue(TestSupport.startsWith(bytes, "%PDF"));
	}

	@Test
	void reportsDirectoryMustBeConfigured() throws Exception
	{
		IClientPluginAccess access = client(IClientPluginAccess.HEADLESS_CLIENT);
		JasperReportsPlugin p = new JasperReportsPlugin();
		p.initialize(access);
		p.setJasperReportsDirectory(" ");
		JasperReportsProvider prov = (JasperReportsProvider)p.getScriptObject();
		assertThrows(Exception.class, () -> prov.js_runReport(TestSupport.dataSet(), TestSupport.REPORT, null, OUTPUT_FORMAT.PDF, params()));
	}
}
