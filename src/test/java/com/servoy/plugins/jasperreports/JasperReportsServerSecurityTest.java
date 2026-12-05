package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Every client supplied file name and directory must stay inside the server side report directory or
 * extra directories. These cases cover the CodeQL java/path-injection findings on JasperReportsServer.
 */
class JasperReportsServerSecurityTest
{
	@TempDir
	Path tmp;

	private File reports;
	private File evil;
	private File extra1;
	private File extra2;
	private JasperReportsServer server;

	@BeforeEach
	void setUp() throws Exception
	{
		reports = Files.createDirectories(tmp.resolve("reports")).toFile().getCanonicalFile();
		Files.createDirectories(reports.toPath().resolve("sub"));
		evil = Files.createDirectories(tmp.resolve("reports_evil")).toFile().getCanonicalFile();
		Files.writeString(evil.toPath().resolve("secret.txt"), "SECRET");
		Files.writeString(tmp.resolve("outside.txt"), "OUTSIDE");
		Files.writeString(reports.toPath().resolve("inside.txt"), "INSIDE");
		extra1 = Files.createDirectories(tmp.resolve("extra1")).toFile().getCanonicalFile();
		extra2 = Files.createDirectories(tmp.resolve("extra2")).toFile().getCanonicalFile();
		Files.createDirectories(extra1.toPath().resolve("a"));
		Files.createDirectories(extra2.toPath().resolve("b"));
		Files.writeString(extra2.toPath().resolve("logo.png"), "PNG");
		Files.writeString(extra2.toPath().resolve("styles.jrtx"), "<jasperTemplate/>");
		server = TestSupport.server(reports, extra1.getPath() + "," + extra2.getPath(), true);
	}

	// --- readFile

	@Test
	void readFileInsideReportsDirectory() throws Exception
	{
		assertArrayEquals("INSIDE".getBytes(StandardCharsets.UTF_8), server.readFile("c", "inside.txt", null));
	}

	@Test
	void readFileFromSiblingDirectoryWithSamePrefixIsRejected()
	{
		// used to return "SECRET": the containment check was a plain String.startsWith
		assertThrows(IllegalArgumentException.class, () -> server.readFile("c", "../reports_evil/secret.txt", null));
	}

	@Test
	void readFileWithParentTraversalIsRejected()
	{
		assertThrows(IllegalArgumentException.class, () -> server.readFile("c", "../outside.txt", null));
		assertThrows(IllegalArgumentException.class, () -> server.readFile("c", "sub/../../outside.txt", null));
	}

	@Test
	void readFileMissingOrDirectory()
	{
		assertThrows(IllegalArgumentException.class, () -> server.readFile("c", "missing.txt", null));
		assertThrows(IllegalArgumentException.class, () -> server.readFile("c", "sub", null));
	}

	@Test
	void readFileWithoutAccessReturnsNull() throws Exception
	{
		JasperReportsServer noAccess = TestSupport.server(reports, null, false);
		assertNull(noAccess.readFile("c", "inside.txt", null));
	}

	// --- writeFile / deleteFile

	@Test
	void writeAndDeleteInsideReportsDirectory() throws Exception
	{
		assertTrue(server.writeFile("c", "sub/new.txt", "NEW".getBytes(StandardCharsets.UTF_8), null));
		assertEquals("NEW", Files.readString(reports.toPath().resolve("sub/new.txt")));
		assertTrue(server.deleteFile("c", "sub/new.txt", null));
		assertFalse(Files.exists(reports.toPath().resolve("sub/new.txt")));
	}

	@Test
	void writeOutsideReportsDirectoryIsRejected()
	{
		assertThrows(IllegalArgumentException.class, () -> server.writeFile("c", "../reports_evil/new.txt", new byte[] { 1 }, null));
		assertFalse(Files.exists(evil.toPath().resolve("new.txt")));
	}

	@Test
	void deleteOutsideReportsDirectoryIsRejected()
	{
		assertThrows(IllegalArgumentException.class, () -> server.deleteFile("c", "../reports_evil/secret.txt", null));
		assertTrue(Files.exists(evil.toPath().resolve("secret.txt")));
	}

	@Test
	void deleteMissingFileFails()
	{
		assertThrows(java.io.IOException.class, () -> server.deleteFile("c", "missing.txt", null));
	}

	@Test
	void writeAndDeleteWithoutAccess() throws Exception
	{
		JasperReportsServer noAccess = TestSupport.server(reports, null, false);
		assertFalse(noAccess.writeFile("c", "x.txt", new byte[] { 1 }, null));
		assertFalse(noAccess.deleteFile("c", "inside.txt", null));
		assertTrue(Files.exists(reports.toPath().resolve("inside.txt")));
	}

	// --- relative reports directory

	@Test
	void relativeReportsDirectory() throws Exception
	{
		assertEquals(JasperReportsServer.adjustFile(new File(reports, "sub").getPath()), server.getCheckedRelativeReportsPath("sub"));
		assertEquals(server.getReportDirectory(), server.getCheckedRelativeReportsPath(null));
		assertEquals(server.getReportDirectory(), server.getCheckedRelativeReportsPath(""));
	}

	@Test
	void relativeReportsDirectoryOutsideIsRejected()
	{
		assertThrows(SecurityException.class, () -> server.getCheckedRelativeReportsPath("../reports_evil"));
		String traversal = reports.getPath() + File.separator + ".." + File.separator + "reports_evil";
		if (traversal.startsWith("/"))
		{
			// on unix a path starting with a separator that is not inside the reports directory is taken relative to it,
			// so it resolves to <reports>/tmp/.../reports_evil, which does not exist
			assertThrows(FileNotFoundException.class, () -> server.getCheckedRelativeReportsPath(traversal));
		}
		else
		{
			assertThrows(SecurityException.class, () -> server.getCheckedRelativeReportsPath(traversal));
		}
	}

	@Test
	void relativeReportsDirectoryMissing()
	{
		assertThrows(FileNotFoundException.class, () -> server.getCheckedRelativeReportsPath("nope"));
	}

	// --- extra directories

	@Test
	void extraDirectoriesAllRelativePathsAreReturned() throws Exception
	{
		// the old code returned after the first path; every path must be checked and returned
		String result = server.getCheckedExtraDirectoriesRelativePath("a,b");
		assertEquals(JasperReportsServer.adjustFile(new File(extra1, "a").getPath()) + "," + JasperReportsServer.adjustFile(new File(extra2, "b").getPath()), result);
	}

	@Test
	void extraDirectoriesOutsideIsRejected()
	{
		assertThrows(SecurityException.class, () -> server.getCheckedExtraDirectoriesRelativePath("../reports_evil"));
	}

	@Test
	void extraDirectoriesMissing()
	{
		assertThrows(FileNotFoundException.class, () -> server.getCheckedExtraDirectoriesRelativePath("nope"));
	}

	@Test
	void extraDirectoriesDefaultsAndUnset() throws Exception
	{
		assertEquals(server.getExtraDirectories(), server.getCheckedExtraDirectoriesRelativePath(null));
		JasperReportsServer noExtra = TestSupport.server(reports, null, true);
		assertNull(noExtra.getCheckedExtraDirectoriesRelativePath(null));
		assertNull(noExtra.getCheckedExtraDirectoriesRelativePath(""));
		assertThrows(FileNotFoundException.class, () -> noExtra.getCheckedExtraDirectoriesRelativePath("a"));
	}

	// --- resources loaded while filling a report

	@Test
	void loadImageFromExtraDirectory() throws Exception
	{
		assertArrayEquals("PNG".getBytes(StandardCharsets.UTF_8), server.loadImage("c", "logo.png"));
	}

	@Test
	void loadImageOutsideExtraDirectoriesIsRejected()
	{
		assertThrows(IllegalArgumentException.class, () -> server.loadImage("c", "../reports_evil/secret.txt"));
		assertThrows(IllegalArgumentException.class, () -> server.loadImage("c", "missing.png"));
	}

	@Test
	void loadTemplateFromExtraDirectory() throws Exception
	{
		assertNotNull(server.loadTemplate("c", "styles.jrtx"));
		assertThrows(IllegalArgumentException.class, () -> server.loadTemplate("c", "../reports_evil/secret.txt"));
	}

	@Test
	void loadReportOutsideReportsDirectoryIsRejected()
	{
		assertThrows(IllegalArgumentException.class, () -> server.loadReport("c", "../reports_evil/secret.txt"));
	}

	@Test
	void resourceLoadingRequiresAccess() throws Exception
	{
		JasperReportsServer noAccess = TestSupport.server(reports, extra2.getPath(), false);
		assertNull(noAccess.loadImage("c", "logo.png"));
		assertNull(noAccess.loadTemplate("c", "styles.jrtx"));
		assertNull(noAccess.loadReport("c", "inside.txt"));
		assertNull(noAccess.getReports("c", true, true));
		assertNull(noAccess.getReports("c", "*"));
	}

	// --- reports

	@Test
	void reportOutsideReportsDirectoryIsNotLoaded() throws Exception
	{
		// the old code tried the name relative to the working directory (and as absolute path) first
		File outsideReport = TestSupport.writeJrxml(evil, "outside.jrxml");
		assertThrows(IllegalArgumentException.class, () -> server.getJasperReport("c", "../reports_evil/outside.jrxml", null));
		if (!outsideReport.getAbsolutePath().startsWith("/"))
		{
			assertThrows(IllegalArgumentException.class, () -> server.getJasperReport("c", outsideReport.getAbsolutePath(), null));
		}
	}

	@Test
	void compileDestinationOutsideReportsDirectoryIsRejected() throws Exception
	{
		TestSupport.writeJrxml(reports, TestSupport.REPORT);
		// jasperCompile wraps every failure in a plain Exception, keeping only the message
		Exception e = assertThrows(Exception.class, () -> server.jasperCompile("c", TestSupport.REPORT, "../reports_evil/out.jasper", null));
		assertTrue(e.getMessage().contains("is not allowed"), e.getMessage());
		assertFalse(Files.exists(evil.toPath().resolve("out.jasper")));
		assertThrows(Exception.class, () -> server.jasperCompile("c", "../reports_evil/x.jrxml", null, null));
	}
}
