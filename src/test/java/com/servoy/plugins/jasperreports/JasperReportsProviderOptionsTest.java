package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.HashMap;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import com.servoy.j2db.dataprocessing.IDatabaseManager;
import com.servoy.j2db.plugins.IClientPluginAccess;
import com.servoy.j2db.plugins.IPluginManager;
import com.servoy.j2db.plugins.IServerAccess;

import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.JRBasePrintPage;
import net.sf.jasperreports.engine.base.JRBasePrintText;

/**
 * Output options, serving the result to the NG client, database reports, moving the table of contents and the
 * error handling of the scripting API.
 */
class JasperReportsProviderOptionsTest
{
	@TempDir
	Path tmp;

	private File reports;
	private File out;
	private IServerAccess serverAccess;
	private JasperReportsServer server;

	@BeforeEach
	void setUp() throws Exception
	{
		reports = Files.createDirectories(tmp.resolve("reports")).toFile().getCanonicalFile();
		out = Files.createDirectories(tmp.resolve("out")).toFile();
		TestSupport.writeJrxml(reports, TestSupport.REPORT);
		serverAccess = TestSupport.serverAccess(reports, null, true);
		server = new JasperReportsServer();
		server.initialize(serverAccess);
	}

	private <T extends IClientPluginAccess> T configure(T access, int applicationType, Object service) throws Exception
	{
		when(access.getServerService("servoy.IJasperReportService")).thenReturn((java.rmi.Remote)service);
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

	private static JasperReportsProvider provider(IClientPluginAccess access) throws Exception
	{
		JasperReportsPlugin plugin = new JasperReportsPlugin();
		plugin.initialize(access);
		return (JasperReportsProvider)plugin.getScriptObject();
	}

	private JasperReportsProvider headless() throws Exception
	{
		return provider(configure(mock(IClientPluginAccess.class), IClientPluginAccess.HEADLESS_CLIENT, server));
	}

	private static Map<String, Object> params()
	{
		Map<String, Object> params = new HashMap<String, Object>();
		params.put("TITLE", "Options");
		return params;
	}

	@Test
	void ngClientServesTheResultToTheBrowser() throws Exception
	{
		ServingClient client = configure(mock(ServingClient.class), IClientPluginAccess.NG_CLIENT, server);
		when(client.serveResource(anyString(), any(byte[].class), anyString())).thenReturn("/resources/report.pdf");
		JasperReportsProvider ng = provider(client);

		byte[] pdf = ng.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, null, OUTPUT_FORMAT.VIEW, params());

		ArgumentCaptor<String> name = ArgumentCaptor.forClass(String.class);
		verify(client).serveResource(name.capture(), eq(pdf), eq(JasperReportsWebViewer.MIME_TYPE_PDF));
		// without a file name a time stamped name with the extension of the format is used
		assertTrue(name.getValue().matches("report_\\d{14}\\.pdf"), name.getValue());
		verify(client).showURL("/resources/report.pdf", "_self", null, 0);

		// with DOWNLOAD the given file name is served
		Map<String, Object> download = new HashMap<String, Object>();
		download.put("DOWNLOAD", Boolean.TRUE);
		download.put("FILENAME", "orders.xlsx");
		byte[] xlsx = ng.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, download, OUTPUT_FORMAT.XLSX, params());
		verify(client).serveResource("orders.xlsx", xlsx, JasperReportsWebViewer.MIME_TYPE_XLSX);
	}

	@Test
	void outputOptionVariants() throws Exception
	{
		JasperReportsProvider provider = headless();
		// a File object (like a JSFile) is used by its path
		File asFile = new File(out, "file.pdf");
		provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, asFile, OUTPUT_FORMAT.PDF, params());
		assertTrue(asFile.isFile());
		// the old print options (a flag instead of a file) do not count as a file name: the PDF is only returned
		assertTrue(TestSupport.startsWith(provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, Boolean.TRUE, OUTPUT_FORMAT.PRINT, params()), "%PDF"));
		byte[] pdf = provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, "true", OUTPUT_FORMAT.PRINT, params());
		assertTrue(TestSupport.startsWith(pdf, "%PDF"));
		assertTrue(!new File("true").exists());
		// a printer name for print is now just used as the output file
		File printed = new File(out, "printed.pdf");
		provider.js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, printed.getPath(), OUTPUT_FORMAT.PRINT, params());
		assertTrue(printed.isFile());
	}

	@Test
	void moveTableOfContentsOnARun() throws Exception
	{
		byte[] bytes = headless().js_runReport(INPUT_TYPE.CSV, TestSupport.CSV, ",", TestSupport.REPORT, new File(out, "toc.pdf").getPath(), OUTPUT_FORMAT.PDF, params(), null, Boolean.TRUE);
		assertTrue(TestSupport.startsWith(bytes, "%PDF"));
	}

	private static JasperPrint printWithPages(String... texts)
	{
		JasperPrint print = new JasperPrint();
		for (String text : texts)
		{
			JRBasePrintPage page = new JRBasePrintPage();
			JRBasePrintText element = new JRBasePrintText(print.getDefaultStyleProvider());
			element.setText(text);
			page.addElement(element);
			print.addPage(page);
		}
		return print;
	}

	private static String texts(JasperPrint print)
	{
		StringBuilder sb = new StringBuilder();
		print.getPages().forEach(p -> sb.append(((JRBasePrintText)p.getElements().get(0)).getFullText()).append(','));
		return sb.toString();
	}

	@Test
	void tableOfContentsPagesAreMovedToTheInsertPage() throws Exception
	{
		Method insertPage = JasperReportsProvider.class.getDeclaredMethod("getInsertPage", JasperPrint.class);
		Method move = JasperReportsProvider.class.getDeclaredMethod("moveTableOfContents", JasperPrint.class, int.class);
		insertPage.setAccessible(true);
		move.setAccessible(true);

		JasperPrint print = printWithPages("cover", "intro", "HIDDEN TEXT TO MARK THE INSERT PAGE", "HIDDEN TEXT TO MARK THE BEGINNING OF THE TABEL OF CONTENTS", "toc 2");
		int insert = ((Integer)insertPage.invoke(null, print)).intValue();
		assertEquals(2, insert);
		move.invoke(null, print, Integer.valueOf(insert));
		assertEquals("cover,intro,HIDDEN TEXT TO MARK THE BEGINNING OF THE TABEL OF CONTENTS,toc 2,HIDDEN TEXT TO MARK THE INSERT PAGE,", texts(print));

		// no marker: nothing is found and nothing moves
		JasperPrint plain = printWithPages("a", "b");
		assertEquals(Integer.valueOf(-1), insertPage.invoke(null, plain));
		assertSame(plain, move.invoke(null, plain, Integer.valueOf(-1)));
		assertEquals("a,b,", texts(plain));
		assertEquals(Integer.valueOf(-1), insertPage.invoke(null, (Object)null));
		assertEquals(null, move.invoke(null, null, Integer.valueOf(0)));
	}

	@Test
	void databaseReportRunsOnTheServerConnection() throws Exception
	{
		Connection connection = mock(Connection.class);
		when(serverAccess.getDBServerConnection("example_data", null)).thenReturn(connection);
		JasperReportsProvider provider = headless();
		byte[] bytes = provider.js_runReport("example_data", TestSupport.REPORT, new File(out, "db.pdf").getPath(), OUTPUT_FORMAT.PDF, params());
		assertNotNull(bytes);
		// without a transaction the connection is closed after the fill
		verify(connection).close();
		// the deprecated jasperReport is the same call
		assertNotNull(provider.js_jasperReport("example_data", TestSupport.REPORT, new File(out, "db2.pdf").getPath(), OUTPUT_FORMAT.PDF, params()));
		assertNotNull(provider.js_jasperReport("example_data", TestSupport.REPORT, new File(out, "db3.pdf").getPath(), OUTPUT_FORMAT.PDF, params(), "en"));
	}

	@Test
	void databaseReportWithLegacyNullInputTypeAndTransaction() throws Exception
	{
		Connection connection = mock(Connection.class);
		when(serverAccess.getDBServerConnection("example_data", "tx1")).thenReturn(connection);
		assertNotNull(server.getJasperPrint("c", null, "example_data", null, "tx1", TestSupport.REPORT, params(), null, null));
		assertNotNull(server.getJasperPrint("c", INPUT_TYPE.DB, "example_data", null, "tx1", TestSupport.REPORT, params(), null, null));
		// no connection for a legacy run
		assertThrows(IllegalArgumentException.class, () -> server.getJasperPrint("c", null, "other", null, null, TestSupport.REPORT, params(), null, null));
	}

	@Test
	void serviceErrorsAreReportedAsExceptions() throws Exception
	{
		IJasperReportsService service = mock(IJasperReportsService.class);
		when(service.getReportDirectory()).thenReturn(reports.getPath());
		when(service.getReports(anyString(), any(Boolean.class).booleanValue(), any(Boolean.class).booleanValue())).thenThrow(new IllegalStateException("list failed"));
		when(service.getReports(anyString(), anyString())).thenThrow(new IllegalStateException("filter failed"));
		when(Boolean.valueOf(service.jasperCompile(anyString(), anyString(), any(), any()))).thenThrow(new NoClassDefFoundError("compiler missing"));
		JasperReportsProvider provider = provider(configure(mock(IClientPluginAccess.class), IClientPluginAccess.HEADLESS_CLIENT, service));

		assertEquals("list failed", assertThrows(Exception.class, () -> provider.js_getReports()).getMessage());
		assertEquals("filter failed", assertThrows(Exception.class, () -> provider.js_getReports("*x*")).getMessage());
		// an Error from the compiler (for instance a missing jar) is turned into a script exception
		assertEquals("compiler missing", assertThrows(Exception.class, () -> provider.js_compileReport("a.jrxml")).getMessage());
	}

	@Test
	void serverCompileErrorIsReportedAsException() throws Exception
	{
		IPluginManager failing = mock(IPluginManager.class);
		when(failing.getClassLoader()).thenThrow(new NoClassDefFoundError("no loader"));
		when(serverAccess.getPluginManager()).thenReturn(failing);
		assertEquals("no loader", assertThrows(Exception.class, () -> server.jasperCompile("c", TestSupport.REPORT, null, null)).getMessage());
	}

	@Test
	void pluginBasics() throws Exception
	{
		JasperReportsPlugin plugin = new JasperReportsPlugin();
		plugin.load();
		plugin.propertyChange(null);
		assertNotNull(plugin.getProperties());
		IClientPluginAccess access = configure(mock(IClientPluginAccess.class), IClientPluginAccess.HEADLESS_CLIENT, null);
		plugin.initialize(access);
		// no service: the lookup fails with a readable error
		assertThrows(RuntimeException.class, () -> plugin.connectJasperService());
		plugin.unload();

		server.load();
		server.unload();
		// the documentation generator uses the default constructor
		assertArrayEquals(new Class[] { INPUT_TYPE.class, OUTPUT_FORMAT.class }, new JasperReportsProvider().getAllReturnedTypes());
	}
}
