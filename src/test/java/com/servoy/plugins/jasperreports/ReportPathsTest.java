package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportPathsTest
{
	@TempDir
	Path tmp;

	private File reports;

	@BeforeEach
	void setUp() throws Exception
	{
		reports = Files.createDirectories(tmp.resolve("reports")).toFile().getCanonicalFile();
		Files.createDirectories(tmp.resolve("reports_evil"));
	}

	@Test
	void relativeNameResolvesInsideBase() throws Exception
	{
		File f = ReportPaths.resolveInside(reports.getPath(), "sub/report.jrxml");
		assertEquals(new File(reports, "sub/report.jrxml").getCanonicalFile(), f);
	}

	@Test
	void leadingSeparatorIsRelativeToBase() throws Exception
	{
		assertEquals(new File(reports, "sub/r.jrxml").getCanonicalFile(), ReportPaths.resolveInside(reports.getPath(), "/sub/r.jrxml"));
		assertEquals(new File(reports, "sub/r.jrxml").getCanonicalFile(), ReportPaths.resolveInside(reports.getPath(), "\\sub\\r.jrxml"));
	}

	@Test
	void absoluteNameInsideBaseIsAccepted() throws Exception
	{
		File inside = new File(reports, "a.jrxml");
		assertEquals(inside.getCanonicalFile(), ReportPaths.resolveInside(reports.getPath(), inside.getAbsolutePath()));
	}

	@Test
	void baseItselfIsInside() throws Exception
	{
		assertEquals(reports, ReportPaths.resolveInside(reports.getPath(), "."));
	}

	@Test
	void parentTraversalIsRejected()
	{
		assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(reports.getPath(), "../secret.txt"));
		assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(reports.getPath(), "sub/../../secret.txt"));
	}

	@Test
	void siblingWithSamePrefixIsRejected()
	{
		// this used to pass the old startsWith check: ".../reports_evil" starts with ".../reports"
		assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(reports.getPath(), "../reports_evil/secret.txt"));
		assertFalse(ReportPaths.isInside(reports, tmp.resolve("reports_evil").toFile()));
	}

	@Test
	void absoluteNameOutsideBaseIsRejected() throws Exception
	{
		String outside = tmp.resolve("reports_evil").resolve("x.txt").toFile().getAbsolutePath();
		if (outside.startsWith("/"))
		{
			// on unix an absolute path starts with a separator and is then taken relative to the base
			assertEquals(new File(reports, outside.substring(1)).getCanonicalFile(), ReportPaths.resolveInside(reports.getPath(), outside));
		}
		else
		{
			assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(reports.getPath(), outside));
		}
	}

	@Test
	void absoluteNameInsideRootButOutsideBaseIsAccepted() throws Exception
	{
		// base is a client set sub directory, root is the server reports directory
		File sub = Files.createDirectories(reports.toPath().resolve("sub")).toFile();
		File other = new File(reports, "other/r.jrxml");
		assertEquals(other.getCanonicalFile(), ReportPaths.resolveInside(sub.getPath(), other.getAbsolutePath(), reports.getPath()));
		// relative names still have to stay in the base directory
		assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(sub.getPath(), "../other/r.jrxml", reports.getPath()));
	}

	@Test
	void absoluteNameOutsideRootIsRejected()
	{
		String outside = tmp.resolve("reports_evil").resolve("x.jrxml").toFile().getAbsolutePath();
		if (!outside.startsWith("/"))
		{
			assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(reports.getPath(), outside, reports.getPath()));
		}
		String traversal = reports.getAbsolutePath() + File.separator + ".." + File.separator + "reports_evil" + File.separator + "x.jrxml";
		if (!traversal.startsWith("/"))
		{
			assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(reports.getPath(), traversal, reports.getPath()));
		}
	}

	@Test
	void adjustFileAlwaysUsesForwardSlashes()
	{
		assertEquals("c:/servoy/reports/sub/r.jrxml", JasperReportsServer.adjustFile("c:\\servoy\\reports\\sub/r.jrxml"));
		assertEquals("/opt/reports/r.jrxml", JasperReportsServer.adjustFile("/opt/reports/r.jrxml"));
	}

	@Test
	void nullArgumentsAreRejected()
	{
		assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(null, "a"));
		assertThrows(SecurityException.class, () -> ReportPaths.resolveInside(reports.getPath(), null));
	}

	@Test
	void isInsideIsPerSegment()
	{
		assertTrue(ReportPaths.isInside(reports, new File(reports, "x/y")));
		assertTrue(ReportPaths.isInside(reports, reports));
		assertFalse(ReportPaths.isInside(reports, reports.getParentFile()));
	}
}
