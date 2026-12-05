package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.j2db.dataprocessing.IFoundSet;
import com.servoy.j2db.dataprocessing.IRecord;
import com.servoy.j2db.plugins.IClientPluginAccess;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRCsvDataSource;
import net.sf.jasperreports.engine.data.JRXmlDataSource;

/**
 * End-to-end: compile a small report, fill it from the supported data sources and export it to every output format.
 */
class JasperReportRunnerTest
{
	private static JasperReport report;

	@TempDir
	Path tmp;

	private String reportsDir;

	@BeforeAll
	static void compile() throws JRException
	{
		report = TestSupport.compiledReport();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		reportsDir = Files.createDirectories(tmp.resolve("reports")).toString();
	}

	private Map<String, Object> params()
	{
		Map<String, Object> params = new HashMap<String, Object>();
		params.put("TITLE", "My title");
		return params;
	}

	private JasperPrint fillFromDataSet() throws JRException
	{
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		JasperPrintResult result = JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, params(), reportsDir, null);
		assertNull(result.getGarbageMan());
		return result.getJasperPrint();
	}

	private static String text(byte[] bytes)
	{
		return new String(bytes, StandardCharsets.UTF_8);
	}

	@Test
	void fillsFromDataSet() throws Exception
	{
		JasperPrint print = fillFromDataSet();
		assertEquals(1, print.getPages().size());
		assertEquals("65535", print.getProperty("MAXIMUM_ROWS_PER_SHEET"));
		String csv = text(JasperReportRunner.getJasperBytes(OUTPUT_FORMAT.CSV, print, null, null));
		assertTrue(csv.contains("first") && csv.contains("second") && csv.contains("My title"), csv);
	}

	@Test
	void fillsFromCsv() throws Exception
	{
		JRCsvDataSource csvSource = new JRCsvDataSource(new ByteArrayInputStream(TestSupport.CSV.getBytes(StandardCharsets.UTF_8)));
		csvSource.setUseFirstRowAsHeader(true);
		csvSource.setRecordDelimiter("\n");
		JasperPrint print = JasperReportRunner.getJasperPrint(INPUT_TYPE.CSV, null, csvSource, report, params(), reportsDir, null).getJasperPrint();
		String txt = text(JasperReportRunner.getJasperBytes(OUTPUT_FORMAT.CSV, print, null, null));
		assertTrue(txt.contains("second") && txt.contains("20"), txt);
	}

	@Test
	void fillsFromXml() throws Exception
	{
		JRXmlDataSource xmlSource = new JRXmlDataSource(new ByteArrayInputStream(TestSupport.XML.getBytes(StandardCharsets.UTF_8)), "/rows/row");
		Map<String, Object> params = params();
		JasperPrint print = JasperReportRunner.getJasperPrint(INPUT_TYPE.XML, null, xmlSource, report, params, reportsDir, null).getJasperPrint();
		String txt = text(JasperReportRunner.getJasperBytes(OUTPUT_FORMAT.CSV, print, null, null));
		assertTrue(txt.contains("first") && txt.contains("10"), txt);
	}

	@Test
	void fillsFromFoundSet() throws Exception
	{
		IFoundSet foundSet = mock(IFoundSet.class);
		when(Integer.valueOf(foundSet.getSize())).thenReturn(Integer.valueOf(2));
		IRecord r0 = mock(IRecord.class);
		when(r0.getValue("name")).thenReturn("fs-first");
		when(r0.getValue("amount")).thenReturn(Integer.valueOf(1));
		IRecord r1 = mock(IRecord.class);
		when(r1.getValue("name")).thenReturn("fs-second");
		when(r1.getValue("amount")).thenReturn(Integer.valueOf(2));
		when(foundSet.getRecord(0)).thenReturn(r0);
		when(foundSet.getRecord(1)).thenReturn(r1);
		JRFoundSetDataSource ds = new JRFoundSetDataSource(mock(IClientPluginAccess.class), foundSet);
		JasperPrint print = JasperReportRunner.getJasperPrint(null, null, ds, report, params(), reportsDir, null).getJasperPrint();
		String txt = text(JasperReportRunner.getJasperBytes(OUTPUT_FORMAT.CSV, print, null, null));
		assertTrue(txt.contains("fs-first") && txt.contains("fs-second") && txt.contains("2"), txt);
	}

	@Test
	void setsReportAndSubreportDirectoryParameters() throws Exception
	{
		Map<String, Object> params = params();
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, params, reportsDir, "extraA,extraB");
		String unixDir = JasperReportRunner.adjustFileUnix(reportsDir);
		assertEquals(unixDir, params.get("report_directory"));
		assertEquals(unixDir + "/", params.get("SUBREPORT_DIR"));
		assertEquals("extraA", params.get("extra_directory_1"));
		assertEquals("extraB", params.get("extra_directory_2"));
	}

	@Test
	void relativeSubreportDirectoryIsResolvedAgainstReportsDirectory() throws Exception
	{
		Map<String, Object> params = params();
		params.put("SUBREPORT_DIR", "sub/");
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, params, reportsDir, null);
		assertEquals(JasperReportRunner.adjustFileUnix(reportsDir) + "/sub/", params.get("SUBREPORT_DIR"));
	}

	@Test
	void absoluteSubreportDirectoryIsRejected()
	{
		Map<String, Object> params = params();
		params.put("SUBREPORT_DIR", new File(reportsDir).getAbsolutePath());
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		assertThrows(JRException.class, () -> JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, params, reportsDir, null));
	}

	@Test
	void maximumRowsPerSheetIsTakenFromParameters() throws Exception
	{
		Map<String, Object> params = params();
		params.put("MAXIMUM_ROWS_PER_SHEET", Integer.valueOf(100));
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		JasperPrint print = JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, params, reportsDir, null).getJasperPrint();
		assertEquals("100", print.getProperty("MAXIMUM_ROWS_PER_SHEET"));
		assertTrue(!params.containsKey("MAXIMUM_ROWS_PER_SHEET"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "file", "swapFile", "gZip" })
	void virtualizersAreInstalledAndCleanedUp(String type) throws Exception
	{
		Map<String, Object> params = params();
		params.put("VIRTUALIZER_TYPE", type);
		params.put("PAGE_OUT_DIR", tmp.toString());
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		JasperPrintResult result = JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, params, reportsDir, null);
		assertNotNull(result.getGarbageMan());
		assertNotNull(JasperReportRunner.getJasperBytes(OUTPUT_FORMAT.PDF, result.getJasperPrint(), null, null));
		new JasperReportRunner(null).cleanupJasperPrint(result.getGarbageMan());
	}

	@Test
	void unknownVirtualizerAndMissingPageOutDirAreRejected()
	{
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		Map<String, Object> unknown = params();
		unknown.put("VIRTUALIZER_TYPE", "nope");
		assertThrows(JRException.class, () -> JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, unknown, reportsDir, null));
		Map<String, Object> missingDir = params();
		missingDir.put("PAGE_OUT_DIR", tmp.resolve("does-not-exist").toString());
		assertThrows(JRException.class, () -> JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, ds, report, missingDir, reportsDir, null));
	}

	@Test
	void wrongDataSourceForInputTypeIsRejected()
	{
		assertThrows(JRException.class, () -> JasperReportRunner.getJasperPrint(INPUT_TYPE.DB, null, "not a connection", report, params(), reportsDir, null));
		assertThrows(IllegalArgumentException.class, () -> JasperReportRunner.getJasperPrint(INPUT_TYPE.JRD, null, null, report, params(), reportsDir, null));
	}

	@ParameterizedTest
	@ValueSource(strings = { OUTPUT_FORMAT.PDF, OUTPUT_FORMAT.XLS, OUTPUT_FORMAT.XLSX, OUTPUT_FORMAT.XLS_1_SHEET, OUTPUT_FORMAT.EXCEL, OUTPUT_FORMAT.DOCX,
		OUTPUT_FORMAT.ODS, OUTPUT_FORMAT.ODT, OUTPUT_FORMAT.HTML, OUTPUT_FORMAT.XHTML, OUTPUT_FORMAT.RTF, OUTPUT_FORMAT.CSV, OUTPUT_FORMAT.TXT,
		OUTPUT_FORMAT.XML, OUTPUT_FORMAT.JSON_METADATA, OUTPUT_FORMAT.CSV_METADATA, OUTPUT_FORMAT.JRPRINT })
	void exportsEveryOutputFormat(String format) throws Exception
	{
		byte[] bytes = JasperReportRunner.getJasperBytes(format, fillFromDataSet(), null, null);
		assertNotNull(bytes, format);
		// the metadata exporters only write elements that carry export metadata properties; the test report has none
		if (!OUTPUT_FORMAT.JSON_METADATA.equals(format) && !OUTPUT_FORMAT.CSV_METADATA.equals(format)) assertTrue(bytes.length > 0, format);
		if (OUTPUT_FORMAT.PDF.equals(format)) assertTrue(TestSupport.startsWith(bytes, "%PDF"));
		if (OUTPUT_FORMAT.XLSX.equals(format) || OUTPUT_FORMAT.DOCX.equals(format) || OUTPUT_FORMAT.ODS.equals(format) || OUTPUT_FORMAT.ODT.equals(format))
		{
			assertTrue(TestSupport.startsWith(bytes, "PK"), format);
		}
	}

	@Test
	void unsupportedOutputFormatIsRejected()
	{
		assertThrows(JRException.class, () -> JasperReportRunner.getJasperBytes("nope", fillFromDataSet(), null, null));
	}

	@Test
	void exporterParametersAreApplied() throws Exception
	{
		JasperPrint print = fillFromDataSet();
		Map<String, Object> exporterParams = new HashMap<String, Object>();
		exporterParams.put(EXPORTER_PARAMETERS.PAGE_INDEX, Integer.valueOf(0));
		exporterParams.put(EXPORTER_PARAMETERS.START_PAGE_INDEX, Integer.valueOf(0));
		exporterParams.put(EXPORTER_PARAMETERS.END_PAGE_INDEX, Integer.valueOf(0));
		exporterParams.put(EXPORTER_PARAMETERS.OFFSET_X, Integer.valueOf(1));
		exporterParams.put(EXPORTER_PARAMETERS.OFFSET_Y, Integer.valueOf(1));
		exporterParams.put("EXPORTER_PARAMETER:net.sf.jasperreports.export.pdf.metadata.title", "From exporter");
		exporterParams.put("EXPORTER_PARAMETER:", "ignored");
		byte[] bytes = JasperReportRunner.getJasperBytes(OUTPUT_FORMAT.PDF, print, null, exporterParams);
		assertTrue(TestSupport.startsWith(bytes, "%PDF"));
		assertEquals("From exporter", print.getProperty("net.sf.jasperreports.export.pdf.metadata.title"));
	}

	@Test
	void htmlExportWithFileLocationAndExtraDirectories() throws Exception
	{
		Map<String, Object> exporterParams = new HashMap<String, Object>();
		exporterParams.put("REPORT_FILE_LOCATION", tmp.toString());
		byte[] bytes = JasperReportRunner.getJasperBytes(OUTPUT_FORMAT.HTML, fillFromDataSet(), tmp.toString(), exporterParams);
		assertTrue(text(bytes).contains("<html"));
	}

	@Test
	void reportRunnerDelegatesToService() throws Exception
	{
		IJasperReportsService service = mock(IJasperReportsService.class);
		when(service.getJasperReport("c", "r.jrxml", "dir")).thenReturn(report);
		when(service.getCheckedRelativeReportsPath("dir")).thenReturn(reportsDir);
		when(service.getCheckedExtraDirectoriesRelativePath(null)).thenReturn(null);
		JasperReportRunner runner = new JasperReportRunner(service);
		DatasetDataSource ds = new DatasetDataSource(mock(IClientPluginAccess.class), TestSupport.dataSet());
		JasperPrint print = runner.getJasperPrint("c", INPUT_TYPE.JRD, ds, null, null, "r.jrxml", params(), "dir", null).getJasperPrint();
		assertEquals(1, print.getPages().size());
		assertThrows(IllegalArgumentException.class, () -> runner.getJasperPrint("c", INPUT_TYPE.JRD, null, null, null, "r.jrxml", params(), "dir", null));
		assertThrows(IllegalArgumentException.class, () -> runner.getJasperPrint("c", INPUT_TYPE.JRD, ds, null, null, null, params(), "dir", null));
	}

	@Test
	void adjustFileUnix()
	{
		assertEquals("a/b/c", JasperReportRunner.adjustFileUnix("a\\b\\c"));
		assertNull(JasperReportRunner.adjustFileUnix(null));
	}
}
