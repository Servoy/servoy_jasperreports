package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.rmi.Remote;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.j2db.plugins.IServerAccess;
import com.servoy.j2db.plugins.PluginException;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * Server plugin defaults: the default reports directory below the application server and the plugin life cycle.
 */
class JasperReportsServerDefaultsTest
{
	@TempDir
	Path tmp;

	/**
	 * The application server singleton can be set only once per JVM; its directory is read from this field.
	 */
	private static volatile String appServerDir;

	static
	{
		IApplicationServerSingleton singleton = mock(IApplicationServerSingleton.class);
		when(singleton.getServoyApplicationServerDirectory()).thenAnswer(inv -> appServerDir);
		ApplicationServerRegistry.setApplicationServerSingleton(singleton);
	}

	@Test
	void defaultReportsDirectoryIsCreatedBelowTheApplicationServer() throws Exception
	{
		File appServer = Files.createDirectories(tmp.resolve("application_server")).toFile();
		appServerDir = appServer.getPath();
		JasperReportsServer server = TestSupport.server(null, null, true);

		String dir = server.getReportDirectory();

		File expected = new File(appServer, "server/reports");
		assertEquals(JasperReportsServer.adjustFile(expected.getCanonicalPath()), dir);
		assertTrue(expected.isDirectory(), "the default reports directory must be a directory");
		// the default is remembered in the plugin settings
		assertEquals(dir, server.getReportDirectory());
	}

	@Test
	void noApplicationServerDirectoryGivesNoReportsDirectory() throws Exception
	{
		appServerDir = null;
		JasperReportsServer server = TestSupport.server(null, null, true);
		assertEquals(null, server.getReportDirectory());
		assertThrows(java.io.FileNotFoundException.class, () -> server.getCheckedRelativeReportsPath("sub"));
	}

	@Test
	@SuppressWarnings("deprecation")
	void registeringTheServiceCanFail() throws Exception
	{
		IServerAccess access = TestSupport.serverAccess(tmp.toFile(), null, true);
		doThrow(new IllegalStateException("rmi")).when(access).registerRMIService(anyString(), any(Remote.class));
		assertThrows(PluginException.class, () -> new JasperReportsServer().initialize(access));
	}

	@Test
	void reportsAreListedRecursively() throws Exception
	{
		File reports = Files.createDirectories(tmp.resolve("reports")).toFile();
		TestSupport.writeJrxml(reports, "a.jrxml");
		TestSupport.writeJrxml(reports, "deeper/b.jrxml");
		JasperReportsServer server = TestSupport.server(reports, null, true);
		String[] all = server.getReports("c", "*");
		java.util.Arrays.sort(all);
		assertEquals("a.jrxml,deeper/b.jrxml", String.join(",", all));
	}
}
