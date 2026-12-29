package com.servoy.plugins.jasperreports;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.plugins.IPluginManager;
import com.servoy.j2db.plugins.IServerAccess;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.design.JRDesignBand;
import net.sf.jasperreports.engine.design.JRDesignExpression;
import net.sf.jasperreports.engine.design.JRDesignField;
import net.sf.jasperreports.engine.design.JRDesignParameter;
import net.sf.jasperreports.engine.design.JRDesignSection;
import net.sf.jasperreports.engine.design.JRDesignStaticText;
import net.sf.jasperreports.engine.design.JRDesignTextField;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.xml.JRXmlWriter;

/**
 * Shared helpers: a small report design (title parameter + name/amount fields), a data set for it and a
 * JasperReportsServer wired to a mocked IServerAccess with real directories.
 */
final class TestSupport
{
	static final String REPORT = "simple.jrxml";

	private TestSupport()
	{
	}

	static JasperDesign simpleDesign() throws JRException
	{
		JasperDesign design = new JasperDesign();
		design.setName("simple");
		design.setLanguage("java");
		design.setPageWidth(595);
		design.setPageHeight(842);
		design.setColumnWidth(555);

		JRDesignParameter title = new JRDesignParameter();
		title.setName("TITLE");
		title.setValueClass(String.class);
		design.addParameter(title);

		JRDesignField name = new JRDesignField();
		name.setName("name");
		name.setDescription("name");
		name.setValueClass(String.class);
		design.addField(name);

		JRDesignField amount = new JRDesignField();
		amount.setName("amount");
		amount.setDescription("amount");
		amount.setValueClass(String.class);
		design.addField(amount);

		JRDesignBand titleBand = new JRDesignBand();
		titleBand.setHeight(30);
		JRDesignTextField titleText = new JRDesignTextField();
		titleText.setX(0);
		titleText.setY(0);
		titleText.setWidth(555);
		titleText.setHeight(30);
		titleText.setExpression(new JRDesignExpression("$P{TITLE}"));
		titleBand.addElement(titleText);
		design.setTitle(titleBand);

		JRDesignBand detail = new JRDesignBand();
		detail.setHeight(20);
		JRDesignStaticText label = new JRDesignStaticText();
		label.setX(0);
		label.setY(0);
		label.setWidth(100);
		label.setHeight(20);
		label.setText("Row:");
		detail.addElement(label);
		JRDesignTextField nameText = new JRDesignTextField();
		nameText.setX(100);
		nameText.setY(0);
		nameText.setWidth(200);
		nameText.setHeight(20);
		nameText.setExpression(new JRDesignExpression("$F{name}"));
		detail.addElement(nameText);
		JRDesignTextField amountText = new JRDesignTextField();
		amountText.setX(300);
		amountText.setY(0);
		amountText.setWidth(200);
		amountText.setHeight(20);
		amountText.setExpression(new JRDesignExpression("$F{amount}"));
		detail.addElement(amountText);
		((JRDesignSection)design.getDetailSection()).addBand(detail);
		return design;
	}

	/**
	 * A report that prints the name field of each row on a page of its own.
	 */
	static JasperDesign onePagePerRowDesign() throws JRException
	{
		JasperDesign design = new JasperDesign();
		design.setName("paged");
		design.setLanguage("java");
		design.setPageWidth(200);
		design.setPageHeight(50);
		design.setColumnWidth(200);
		design.setTopMargin(0);
		design.setBottomMargin(0);
		design.setLeftMargin(0);
		design.setRightMargin(0);

		JRDesignField name = new JRDesignField();
		name.setName("name");
		name.setDescription("name");
		name.setValueClass(String.class);
		design.addField(name);

		JRDesignBand detail = new JRDesignBand();
		detail.setHeight(50);
		JRDesignTextField nameText = new JRDesignTextField();
		nameText.setX(0);
		nameText.setY(0);
		nameText.setWidth(200);
		nameText.setHeight(50);
		nameText.setExpression(new JRDesignExpression("$F{name}"));
		detail.addElement(nameText);
		((JRDesignSection)design.getDetailSection()).addBand(detail);
		return design;
	}

	static JasperReport compiledReport() throws JRException
	{
		return JasperCompileManager.compileReport(simpleDesign());
	}

	static File writeJrxml(File dir, String fileName) throws JRException
	{
		return writeJrxml(dir, fileName, simpleDesign());
	}

	static File writeJrxml(File dir, String fileName, JasperDesign design) throws JRException
	{
		File file = new File(dir, fileName);
		file.getParentFile().mkdirs();
		JRXmlWriter.writeReport(design, file.getPath(), "UTF-8");
		return file;
	}

	static IDataSet dataSet()
	{
		IDataSet dataSet = mock(IDataSet.class);
		List<Object[]> rows = new ArrayList<Object[]>();
		rows.add(new Object[] { "first", "10" });
		rows.add(new Object[] { "second", "20" });
		when(Integer.valueOf(dataSet.getRowCount())).thenReturn(Integer.valueOf(rows.size()));
		when(dataSet.getColumnNames()).thenReturn(new String[] { "name", "amount" });
		for (int i = 0; i < rows.size(); i++)
		{
			when(dataSet.getRow(i)).thenReturn(rows.get(i));
		}
		return dataSet;
	}

	static final String CSV = "name,amount\nfirst,10\nsecond,20\n";

	static final String XML = "<rows><row><name>first</name><amount>10</amount></row><row><name>second</name><amount>20</amount></row></rows>";

	static IServerAccess serverAccess(File reportsDir, String extraDirs, boolean authenticated)
	{
		IServerAccess access = mock(IServerAccess.class);
		Properties settings = new Properties();
		if (reportsDir != null) settings.setProperty("directory.jasper.report", reportsDir.getPath());
		if (extraDirs != null) settings.setProperty("directories.jasper.extra", extraDirs);
		when(access.getSettings()).thenReturn(settings);
		when(Boolean.valueOf(access.isAuthenticated(anyString()))).thenReturn(Boolean.valueOf(authenticated));
		when(Boolean.valueOf(access.isServerProcess(anyString()))).thenReturn(Boolean.FALSE);
		IPluginManager pluginManager = mock(IPluginManager.class);
		when(pluginManager.getClassLoader()).thenReturn(TestSupport.class.getClassLoader());
		when(access.getPluginManager()).thenReturn(pluginManager);
		return access;
	}

	static JasperReportsServer server(File reportsDir, String extraDirs, boolean authenticated) throws Exception
	{
		JasperReportsServer server = new JasperReportsServer();
		server.initialize(serverAccess(reportsDir, extraDirs, authenticated));
		return server;
	}

	static boolean startsWith(byte[] bytes, String prefix)
	{
		if (bytes == null || bytes.length < prefix.length()) return false;
		for (int i = 0; i < prefix.length(); i++)
		{
			if (bytes[i] != (byte)prefix.charAt(i)) return false;
		}
		return true;
	}

	static Object anyObject()
	{
		return any();
	}
}
