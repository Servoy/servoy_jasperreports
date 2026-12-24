/*
 * ============================================================================
 * GNU Lesser General Public License
 * ============================================================================
 *
 * Servoy - Smart Technology For Smart Clients.
 * Copyright (C) 1997-2012 Servoy BV http://www.servoy.com
 * 
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307, USA.
 * 
 * Servoy B.V.
 * De Brand 26
 * 3823 LJ Amersfoort
 * The Netherlands
 * http://www.servoy.com
 */
/*
 * Modified 2008.October.06 Tom Parry (TP)
 * 
 */
package com.servoy.plugins.jasperreports;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileFilter;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.rmi.RemoteException;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import net.sf.jasperreports.engine.JRDataSource;
import net.sf.jasperreports.engine.JRExpression;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JRTemplate;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRCsvDataSource;
import net.sf.jasperreports.engine.data.JRXmlDataSource;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.util.JRLoader;
import net.sf.jasperreports.engine.xml.JRXmlLoader;
import net.sf.jasperreports.engine.xml.JRXmlTemplateLoader;

import org.apache.commons.io.IOCase;
import org.apache.commons.io.filefilter.WildcardFileFilter;

import com.servoy.j2db.dataprocessing.BufferedDataSet;
import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.plugins.IServerAccess;
import com.servoy.j2db.plugins.IServerPlugin;
import com.servoy.j2db.plugins.PluginException;
import com.servoy.j2db.preference.PreferencePanel;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Debug;
import com.servoy.j2db.util.Utils;

/**
 * Iserver impl.
 */
public class JasperReportsServer implements IJasperReportsService, IServerPlugin {
	
	private Properties settings;
	private IServerAccess application;

	// must have default constructor
	public JasperReportsServer() {
	}
	
	public Properties getProperties() {
		Properties props = new Properties();
		props.put(DISPLAY_NAME, "jasperReports");
		return props;
	}

	public void load() throws PluginException {
	}

	public void initialize(IServerAccess app) throws PluginException {
		application = app;
		settings = app.getSettings();

		// Code to move reports directory setting from
		// "directorie.jasper.report" to "directory.jasper.report"
		if (settings.containsKey("directorie.jasper.report")) {
			settings.setProperty("directory.jasper.report", settings.getProperty("directorie.jasper.report"));
			settings.remove("directorie.jasper.report");
		}
		try {
			app.registerRMIService("servoy.IJasperReportService", this);
		} catch (Exception e) {
			throw new PluginException(e);
		}
	}

	public void unload() throws PluginException {
		settings = null;
	}

	public JasperReport getJasperReport(String clientID, String report, String repdir) throws Exception { 
		
		repdir = getCheckedRelativeReportsPath(repdir);
		
		if (!hasAccess(clientID)) return null;
		
		if (report == null) {
			throw new IllegalArgumentException("No jasperReport <null> has been found or loaded");
		}

		Debug.trace("JasperTrace: Directory: " + repdir);

		// make directory and report unix style
		String jasperDirectory = JasperReportRunner.adjustFileUnix(repdir);
		report = JasperReportRunner.adjustFileUnix(report);

		// the report must be inside the report directory; relative names are resolved against the (client set) report
		// directory, absolute names are allowed when they point inside the server side report directory
		File reportSource;
		try {
			reportSource = ReportPaths.resolveInside(jasperDirectory, report, getReportDirectory());
		} catch (SecurityException e) {
			throw new IllegalArgumentException("No jasperReport " + report + " has been found or loaded in directory " + jasperDirectory);
		}

		// a compiled .jasper file next to the .jrxml is used first
		File reportCompiled = reportSource;
		String sourceName = reportSource.getName();
		if (sourceName.endsWith("jrxml")) {
			reportCompiled = new File(reportSource.getParentFile(), sourceName.substring(0, sourceName.length() - 5) + "jasper");
		}

		JasperReport jasperReport = null;
		if (reportCompiled.isFile()) {
			jasperReport = (JasperReport) JRLoader.loadObject(reportCompiled);
		} else if (reportSource.isFile()) {
			Debug.trace("JasperDebug: find source " + reportSource);
			// switch to the client classloader when loading the report source (needed for spring to properly load fontextensions in webclient)
			ClassLoader savedCl = Thread.currentThread().getContextClassLoader();
			JasperDesign jasperDesign = null;
			try {
				Thread.currentThread().setContextClassLoader(JasperReportRunner.class.getClassLoader()); // get the client class loader (is this "bulletproof"?)
				jasperDesign = JRXmlLoader.load(reportSource);
			} finally {
				Thread.currentThread().setContextClassLoader(savedCl);
			}
			if (jasperDesign != null) {
				jasperReport = JasperCompileManager.compileReport(jasperDesign);
			}
		} else {
			throw new IllegalArgumentException("No jasperReport " + report + " has been found or loaded in directory " + jasperDirectory);
		}

		if (jasperReport == null) {
			throw new IllegalArgumentException("No jasperReport " + report + " has been found or loaded in directory " + jasperDirectory);
		}
		return jasperReport;
	}

	public byte[] getJasperBytes(String clientID, String type, JasperPrint jasperPrint, String extraDirs, Map<String, Object> exporterParams) throws Exception { 
		
		if (!hasAccess(clientID)) return null;
		
		extraDirs = getCheckedExtraDirectoriesRelativePath(extraDirs); 
				
		boolean serviceSet = false;
		if (JasperReportsProvider.jasperReportsLocalService.get() == null) {
			// called from smart client over rmi
			serviceSet = true;
			JasperReportsProvider.jasperReportsLocalService.set(this);
		}
		
		boolean clientIdSet = false; //clientId setting for the server threadLocal
		if (JasperReportsProvider.jasperReportsLocalClientID.get() == null) {
			clientIdSet = true;
			JasperReportsProvider.jasperReportsLocalClientID.set(clientID);
		}
		
		try {
			return JasperReportRunner.getJasperBytes(type, jasperPrint,	extraDirs, exporterParams);
		} finally {
			
			if (serviceSet) {
				JasperReportsProvider.jasperReportsLocalService.set(null);
			}
			if (clientIdSet) {
				JasperReportsProvider.jasperReportsLocalClientID.set(null);
			}
		}
	}

	public boolean jasperCompile(String clientID, String report, String destination, String repdir) throws Exception {
		boolean compiled = false;

		ClassLoader savedCl = Thread.currentThread().getContextClassLoader();
		try
		{
			Thread.currentThread().setContextClassLoader(application.getPluginManager().getClassLoader());
			compiled = _jasperCompile(clientID, report, destination, repdir);
		}
		catch (Error err)
		{
			Debug.error(err);
			throw new Exception(err.getMessage());
		}
		catch (Exception ex)
		{
			Debug.error(ex);
			throw new Exception(ex.getMessage());
		}
		finally
		{
			Thread.currentThread().setContextClassLoader(savedCl);
		}

		return compiled;		
	}
	
	private boolean _jasperCompile(String clientID, String report, String destination, String repdir) throws Exception {

		repdir = getCheckedRelativeReportsPath(repdir);
		
		if (!hasAccess(clientID)) return false;
		
		String compiledFile = null;

		if (report == null) {
			throw new IllegalArgumentException("No jasperReport <null> has been found or loaded");
		}

		// make directory unix style
		String jasperDirectory = JasperReportRunner.adjustFileUnix(repdir);

		// the report must be inside the report directory
		File reportFile;
		try {
			reportFile = ReportPaths.resolveInside(jasperDirectory, JasperReportRunner.adjustFileUnix(report), getReportDirectory());
		} catch (SecurityException e) {
			throw new IllegalArgumentException("No jasperReport " + report + " has been found or loaded");
		}
		
		if (reportFile.exists()) {
			if (destination == null)
				compiledFile = JasperCompileManager.compileReportToFile(reportFile.getPath());
			else
			{
				// the destination must be inside the report directory as well
				File destinationFile;
				try {
					destinationFile = ReportPaths.resolveInside(jasperDirectory, JasperReportRunner.adjustFileUnix(destination), getReportDirectory());
				} catch (SecurityException e) {
					throw new IllegalArgumentException("Writing to " + destination + " is not allowed");
				}

				//compile the report;
				JasperCompileManager.compileReportToFile(reportFile.getPath(), destinationFile.getPath());

				if (destinationFile.exists()) compiledFile = destinationFile.getPath();
			}
		} else {
			throw new IllegalArgumentException("No jasperReport " + report + " has been found or loaded in directory " + jasperDirectory);
		}

		return (compiledFile != null);
	}

	public boolean writeFile(String clientID, String filenm, Object obj, String repdir) throws Exception {
		
		repdir = getCheckedRelativeReportsPath(repdir);
		
		if (!hasAccess(clientID)) return false;
		
		// make directory unix style
		String jasperDirectory = JasperReportRunner.adjustFileUnix(repdir);

		File file;
		try {
			file = ReportPaths.resolveInside(jasperDirectory, JasperReportRunner.adjustFileUnix(filenm), getReportDirectory());
		} catch (SecurityException e) {
			throw new IllegalArgumentException("Jasper writefile: File " + filenm + " is illegal");
		}
		if (file.exists() && !file.canWrite())
			throw new IOException("Jasper writefile: File " + filenm + " can't be written");
		file.createNewFile();
		if (!file.isFile())
			throw new IOException("Jasper writefile: File " + filenm + " is illegal");
		try (FileOutputStream fileoutputstream = new FileOutputStream(file)) {
			fileoutputstream.write((byte[]) obj);
		}
		return true;
	}
	
	public boolean deleteFile(String clientID, String filenm, String repdir) throws Exception {
		
		repdir = getCheckedRelativeReportsPath(repdir);
		
		if (!hasAccess(clientID)) return false;
		
		// make directory unix style
		String jasperDirectory = JasperReportRunner.adjustFileUnix(repdir);

		File file;
		try {
			file = ReportPaths.resolveInside(jasperDirectory, JasperReportRunner.adjustFileUnix(filenm), getReportDirectory());
		} catch (SecurityException e) {
			throw new IllegalArgumentException("Jasper deleteFile: File " + filenm + " is illegal");
		}

		if (!file.exists())
			throw new IOException("Jasper deleteFile: File " + filenm + " does not exist");
		
		if (file.exists() && !file.canWrite())
			throw new IOException("Jasper deleteFile: File " + filenm + " is write protected");
		
		boolean success = file.delete();
		
		if (!success)
			throw new IOException("Jasper deleteFile: File " + filenm + " could not be deleted");
		
		return true;
	}

	public byte[] readFile(String clientID, String filenm, String repdir) throws Exception {
		
		if (!hasAccess(clientID)) return null;
		
		// make directory unix style
		repdir = getCheckedRelativeReportsPath(repdir);
		String jasperDirectory = JasperReportRunner.adjustFileUnix(repdir);

		File file;
		try {
			file = ReportPaths.resolveInside(jasperDirectory, JasperReportRunner.adjustFileUnix(filenm), getReportDirectory());
		} catch (SecurityException e) {
			throw new IllegalArgumentException("Jasper readfile: File " + filenm + " is illegal");
		}
		if (!file.exists())
			throw new IllegalArgumentException("Jasper readfile: File " + filenm + " not found");
		if (!file.isFile())
			throw new IllegalArgumentException("Jasper readfile: File " + filenm + " is illegal");
		if (!file.canRead())
			throw new IllegalArgumentException("Jasper readfile: File " + filenm + " can't be read");

		return Files.readAllBytes(file.toPath());
	}

	private String absolutePathFormatting(String path) throws IOException
	{
		File f = new File(path);
		if (f.isAbsolute()) return adjustFile(f.getCanonicalPath());
		return adjustFile(path);
	}
	
	/**
	 * Return the adjusted and checked absolute path in the report directory directory. 
	 * 
	 * @param pathToReportDir the path to the client-set report directory, relative to the server-side setting
	 * 
	 * @return the absolute path to the relative report directory (will start with the server side report directory path)
	 */
	public String getCheckedRelativeReportsPath(String pathToReportDir) throws RemoteException, Exception {

		String reportDirectory = getReportDirectory();
		if (reportDirectory == null) throw new FileNotFoundException("Report directory not found");
		
		if (pathToReportDir == null || pathToReportDir.length() == 0) return reportDirectory;

		File dir;
		try {
			dir = ReportPaths.resolveInside(reportDirectory, pathToReportDir);
		} catch (SecurityException e) {
			if ((new File(pathToReportDir)).isAbsolute()) throw new SecurityException("Absolute directory setting not allowed");
			throw new SecurityException(pathToReportDir + " is not a valid path in the report directory");
		}
		if (!dir.exists()) throw new FileNotFoundException("Relative path to report directory not found");
		return adjustFile(dir.getPath());
	}
	
	IApplicationServerSingleton getApplicationServer() {
		return ApplicationServerRegistry.get();
	}

	/**
	 * Getting the plugin's reports directory which has been set from the AdminServer page.
	 * 
	 * @return the path to the reports' directory
	 */
	public String getReportDirectory() throws Exception {
		String repDir = settings.getProperty("directory.jasper.report");
		if (repDir == null)
		{
			//default to appserver_dir/server/reports
			Debug.log("Report directory has not being set. Default location will be now set to /application_server/server/reports");
			try
			{
				String appServerDir = adjustFile(getApplicationServer().getServoyApplicationServerDirectory());
				if (appServerDir != null)
				{
					repDir = absolutePathFormatting(appServerDir + (appServerDir.endsWith("/") ? "" : (appServerDir.endsWith("\\") ? "" : "/" )) + "server/reports");
					setReportDirectory(repDir);
					File f = new File(repDir);
					if (!f.exists())
					{
						// the reports directory is a directory (this used to create an empty file)
						f.mkdirs();
					}
				}
			}
			catch (Exception ex)
			{
				Debug.error("Exception encountered while setting default report directory: " + ex.getMessage());
				return null;
			}
		}
		// no setting and no application server directory
		if (repDir == null) return null;
		//safety
		return absolutePathFormatting(repDir);
	}
	
	/**
	 * Setting the (absolute) server-side path to the plugin's reports directory 
	 * 
	 * @param jasperDirectory absolute path to the plugin's reports directory on the server
	 */
	public void setReportDirectory(String jasperDirectory) {
		settings.setProperty("directory.jasper.report", adjustFile(jasperDirectory));
	}
	
	/**
	 * This method is similar to {@linkplain #getCheckedRelativeReportsPath(String)} and returns the absolute path (relative to the 
	 * server-side extra directories setting) to the specified (relative) extra directories path.
	 * 
	 * @param relativePathToExtraDirs extra directories path relative to the server-side setting 
	 * 
	 * @return absolute and corrected path to the server-side extra directories 
	 */
	public String getCheckedExtraDirectoriesRelativePath(String relativePathsToExtraDirs) throws RemoteException, Exception {
		
		String serverExtraDirs = getExtraDirectories();
		if (serverExtraDirs == null)
		{
			// extra directories not set; trying to set to some path, but with no server side extra dirs => exception
			if (relativePathsToExtraDirs != null && relativePathsToExtraDirs.length() > 0) throw new FileNotFoundException("Extra directories not set");
			return null;
		}
			
		if (relativePathsToExtraDirs == null || relativePathsToExtraDirs.length() == 0) return serverExtraDirs;
		
		// every relative path must be inside one of the server side extra directories
		List<String> result = new ArrayList<String>();
		for (String relpath : relativePathsToExtraDirs.split(","))
		{
			relpath = relpath.trim();
			if (relpath.length() == 0) continue;

			String found = null;
			boolean insideAny = false;
			for (String xtradir : serverExtraDirs.split(","))
			{
				xtradir = xtradir.trim();
				if (xtradir.length() == 0) continue;
				File dir;
				try {
					dir = ReportPaths.resolveInside(xtradir, relpath);
				} catch (SecurityException e) {
					continue; // not inside this extra directory
				}
				insideAny = true;
				if (dir.exists())
				{
					found = adjustFile(dir.getPath());
					break;
				}
			}
			if (found == null)
			{
				if (!insideAny)
				{
					if ((new File(relpath)).isAbsolute()) throw new SecurityException("Absolute directory setting on server not allowed");
					throw new SecurityException(relpath + " is not a valid path in any extra directory");
				}
				throw new FileNotFoundException("Relative path to extra directory not found");
			}
			result.add(found);
		}
		
		return result.isEmpty() ? null : String.join(",", result);
	}
	
	/**
	 * Getting the additional resource directories, needed for handling different report needed resources. 
	 * This value can be set from the AdminServer page.
	 * 
	 * @return the path to the additional resource directories
	 */
	public String getExtraDirectories() throws Exception {
		String xtraDirs = settings.getProperty("directories.jasper.extra");
		if (xtraDirs == null)
		{
			return null;
		}
		return xtraDirs;
	}

	public void setExtraDirectories(String extraDirectories) {
		settings.setProperty("directories.jasper.extra", adjustFile(extraDirectories));
	}

	/**
	 * Normalizes the separators of a path to '/', on every OS; Java (and so JasperReports) accepts '/' on Windows as well.
	 */
	public static String adjustFile(String file) {
		return JasperReportRunner.adjustFileUnix(file);
	}

	public static Object getAsRightType(Object value, String className) {

		Object result = null;
		String valueString = "";

		if (value == null)
			return result;

		valueString = value.toString().trim();

		//TODO: Hardcoded dutch values. Check if code is used at all. If so i18n or english
		if (className.equalsIgnoreCase("java.lang.Integer")) {
			if (valueString.equals(""))
				result = Integer.valueOf("0");
			else if (valueString.equalsIgnoreCase("Ja"))
				result = Integer.valueOf("1");
			else if (valueString.equalsIgnoreCase("Nee"))
				result = Integer.valueOf("0");
			else {
				result = Integer.valueOf(valueString);
			}
		} else if (className.equalsIgnoreCase("numeric")) {
			if (value.equals(""))
				result = Float.valueOf("0");
			else {
				/*
				 * String numericformat = "#,##"; DecimalFormat
				 * decimalformat = new DecimalFormat(numericformat); Number
				 * num = decimalformat.parse(columnValue);
				 * ps.setDouble(fieldInfo.queryPos,
				 * Double.valueOf(num.doubleValue()));
				 */
				value = valueString.replace(",".charAt(0), ".".charAt(0));
				result = Double.valueOf(valueString);
			}
		} else if (className.equalsIgnoreCase("float")) {
			if (valueString.equals(""))
				result = Float.valueOf("0");
			else {
				/*
				 * String numericformat = "#,##"; DecimalFormat
				 * decimalformat = new DecimalFormat(numericformat); Number
				 * num = decimalformat.parse(columnValue);
				 * ps.setDouble(fieldInfo.queryPos,
				 * Double.valueOf(num.doubleValue()));
				 */
				valueString = valueString.replace(",".charAt(0), ".".charAt(0));
				result = Float.valueOf(valueString);
			}
		} else if (className.equalsIgnoreCase("double")) {
			if (value.equals(""))
				result = Double.valueOf("0");
			else {
				/*
				 * String numericformat = "#,##"; DecimalFormat
				 * decimalformat = new DecimalFormat(numericformat); Number
				 * num = decimalformat.parse(columnValue);
				 * ps.setDouble(fieldInfo.queryPos,
				 * Double.valueOf(num.doubleValue()));
				 */
				value = valueString.replace(",".charAt(0), ".".charAt(0));
				result = Double.valueOf(valueString);
			}
		} else {
			result = value;
		}

		return result;
	}

	/*
	 * @see IPlugin#getPreferencePanels()
	 */
	public PreferencePanel[] getPreferencePanels() {
		return null;
	}

	public Map<String, String> getRequiredPropertyNames() {
		Map<String, String> req = new HashMap<String, String>();
		req.put("directory.jasper.report", "Reports Directory");
		req.put("directories.jasper.extra", "Extra Directories needed by the Servoy JasperReports Plugin. Paths can be set on the client relative to the server side setting path; for multiple entries, separate with commas.");
		return req;
	}

	public String[] getReports(String clientID, String filePattern) throws Exception {
		if (!hasAccess(clientID)) return null;
		String reportsdir = getReportDirectory();
		List<File> files = getFileListing(new File(reportsdir), filePattern);
		return getListOfFiles(files);
	}
	
	public List<File> getFileListing(File startingDirectory, String filePattern) throws FileNotFoundException
	{
		checkStartingDirectory(startingDirectory);
		FileFilter wildcardFileFilter = new WildcardFileFilter(filePattern,IOCase.INSENSITIVE);
		File[] filesAndDirs = startingDirectory.listFiles(wildcardFileFilter);
		List<File> filesDirs = Arrays.asList(filesAndDirs);
		List<File> result = new ArrayList<File>();
		
		for (int i = 0; i < filesDirs.size(); i++) {
			File file = filesDirs.get(i);
			if (!file.isFile()) {
				List<File> deeperList = getFileListing(file, filePattern);
				result.addAll(deeperList);
			} else {
				result.add(file);
			}
		}
		return result;
	}
	
	public String[] getReports(String clientID, boolean compiled, boolean uncompiled) throws Exception {
		if (!hasAccess(clientID)) return null;
		String reportsdir = getReportDirectory();
		List<File> files = getFileListing(new File(reportsdir), compiled, uncompiled);
		return getListOfFiles(files);
	}
	
	private List<File> getFileListing(File startingDirectory, boolean compiled,
			boolean uncompiled) throws FileNotFoundException {

		checkStartingDirectory(startingDirectory);
		
		List<File> result = new ArrayList<File>();

		ArrayList<String> extensions = new ArrayList<String>();
		if (compiled)
			extensions.add(".JASPER");
		if (uncompiled)
			extensions.add(".JRXML");

		FileFilter filter = new JasperFilter(extensions);
		File[] filesAndDirs = startingDirectory.listFiles(filter);
		List<File> filesDirs = Arrays.asList(filesAndDirs);

		for (int i = 0; i < filesDirs.size(); i++) {
			File file = filesDirs.get(i);
			if (!file.isFile()) {
				List<File> deeperList = getFileListing(file, compiled, uncompiled);
				result.addAll(deeperList);
			} else {
				result.add(file);
			}
		}

		return result;
	}
	
	private void checkStartingDirectory(File startingDirectory) throws FileNotFoundException
	{
		if (startingDirectory == null) {
			throw new IllegalArgumentException("Directory should not be null.");
		}
		if (!startingDirectory.exists()) {
			throw new FileNotFoundException("Directory does not exist: "
					+ startingDirectory);
		}
		if (!startingDirectory.isDirectory()) {
			throw new IllegalArgumentException("Is not a directory: "
					+ startingDirectory);
		}
		if (!startingDirectory.canRead()) {
			throw new IllegalArgumentException("Directory cannot be read: "
					+ startingDirectory);
		}
	}
	
	public String[] getListOfFiles(List<File> files) throws Exception
	{
		String reportsdir = getReportDirectory();
		String[] list = new String[files.size()];

		for (int i = 0; i < files.size(); i++) {

			// the name relative to the reports directory, with '/' as separator
			String filen = adjustFile(new File(reportsdir).getAbsoluteFile().toPath().relativize(files.get(i).getAbsoluteFile().toPath()).toString());
			
			list[i] = filen;
		}
		return list;
	}

	private class JasperFilter implements FileFilter {

		private ArrayList<String> jrext;

		public JasperFilter(ArrayList<String> ext) {
			this.jrext = ext;
		}

		public boolean accept(File file) {
			boolean acc = false;

			for (int i = 0; i < jrext.size(); i++) {
				String ext = jrext.get(i);
				String uname = file.getName().toUpperCase();

				if (uname.endsWith(ext)) {
					acc = true;
					break;
				}

				if (file.isDirectory())
					acc = true;
			}
			return (acc);
		}
	}

	public IDataSet getReportParameters(String clientID, String report, String repdir) throws Exception {

		JasperReport jasperReport = getJasperReport(clientID, report, repdir);

		BufferedDataSet bds = new BufferedDataSet(new String[]{ "Name", "Type", "Description", "Expression", "ForPrompting", "NestedType" }, new ArrayList<Object[]>());

		JRParameter[] params = jasperReport.getParameters();

		for (int i = 0; i < params.length; i++) {
			JRParameter param = params[i];

			if (!param.isSystemDefined()) {

				JRExpression paramExpression = param.getDefaultValueExpression();
				
				bds.addRow(new Object[] {
						param.getName(),
						param.getValueClassName(),
						param.getDescription(),
						paramExpression != null ? paramExpression.getText() : null,
						Boolean.valueOf(param.isForPrompting()),
						param.getNestedTypeName()
				});
			}
		}

		return bds;
	}

	/**
	 * Loads an image from one of the server side extra directories.
	 */
	public byte[] loadImage(String clientID, String img) throws Exception {
		
		if (!hasAccess(clientID)) return null;
		
		File file = getFileToLoadFrom(img);
		if (file == null) throw new IllegalArgumentException("No image file: " + img + " has been found in extra resources directories");
		
		Debug.trace("JasperTrace: Loading image file '" + file + "'");
		
		return JRLoader.loadBytes(file);
	}
	
	/**
	 * Loads a (sub)report from the server side report directory.
	 */
	public JasperReport loadReport(String clientID, String location) throws Exception {

		if (!hasAccess(clientID)) return null;
		
		String repDir = getReportDirectory();
		
		if (new File(location).isAbsolute())
		{
			Debug.warn("Location '" + location + "' designates an absolute pathname; please use a relative pathname.");
		}
		
		File file;
		try {
			file = ReportPaths.resolveInside(repDir, JasperReportRunner.adjustFileUnix(location));
		} catch (SecurityException e) {
			throw new IllegalArgumentException("No jasperReport " + location + " has been found or loaded in directory " + repDir);
		}
		
		Debug.trace("JasperTrace: Loading report '" + file + "'");

		if (file.getName().toLowerCase().endsWith(".jrxml"))
		{
			return JasperCompileManager.compileReport(file.getPath());
		}
		
		final Object obj = JRLoader.loadObject(file);
		if (obj instanceof JasperReport) {
			return (JasperReport) obj;
		}
		return null;
	}
	
	/**
	 * Loads a style template from one of the server side extra directories.
	 */
	public JRTemplate loadTemplate(String clientID, String name) throws Exception {
		
		if (!hasAccess(clientID)) return null;
		
		File file = getFileToLoadFrom(name);
		if (file == null) throw new IllegalArgumentException("No template file: " + name + " has been found in extra resources directories");
		
		Debug.trace("JasperTrace: Loading template file '" + file + "'");
		
		return JRXmlTemplateLoader.load(file);
	}
	
	/**
	 * Finds a resource in the server side extra directories; the first extra directory that contains it wins.
	 * 
	 * @return the file, or null if it is not inside any of the extra directories
	 */
	private File getFileToLoadFrom(String resourceName) throws Exception
	{
		if (new File(resourceName).isAbsolute())
		{
			Debug.warn("Location '" + resourceName + "' designates an absolute pathname; please use a relative pathname.");
		}
		
		String extraDirectories = this.getExtraDirectories();
		if (extraDirectories == null) return null;
		
		for (String xtraDir : extraDirectories.split(","))
		{
			xtraDir = xtraDir.trim();
			if (xtraDir.length() == 0) continue;
			try
			{
				File file = ReportPaths.resolveInside(xtraDir, JasperReportRunner.adjustFileUnix(resourceName));
				if (file.exists()) return file;
			}
			catch (SecurityException e)
			{
				// not inside this extra directory, try the next one
			}
		}
		return null;
	}
	
	/**
	 * Checking if the client application has access for server side operations execution.
	 * 
	 * @param clientId the client application's id
	 * 
	 * @return <b>true</b>, if either we are not in a 5.2.x container, or if we are (in 5.2.x or above) and have access<br>
	 * 	<b>false</b>, otherwise (if we are in a 5.2.x environment and do not have access)
	 */
	private final boolean hasAccess(String clientId) throws Exception {
		
		if (application.isServerProcess(clientId) || application.isAuthenticated(clientId)) { 
			return true; // have access
		}
		else {
			return false; //NO access
		}
	}

	@Override
	public JasperPrintResult getJasperPrint(String clientID, String inputType, Object reportDataSource, String inputOptions, String txid,
			String reportName, Map<String, Object> parameters, String relativeReportsDir, String relativeExtraDirs) throws RemoteException, Exception {

		// first and most important checks: we need a report (name) and a datasource
		if (reportName == null) {
			throw new IllegalArgumentException("No jasperReport <null> has been found or loaded");
		}
		if (reportDataSource == null) {
			throw new IllegalArgumentException("No model or db connection <null> has been found or loaded");
		}
		
		// members
		String dbalias = null;
		JRDataSource jrds = null;
		Connection conn = null;
		JRXmlDataSource dataXMLSource = null;
		JRCsvDataSource dataCSVSource = null;
		JRDataSource dataJRSource = null;
		String dataStrSource = null;
		
		// for legacy purposes (FIXME duplicates or similar around line 1016 )
		if (inputType == null) {
			if (reportDataSource instanceof String) {
				dbalias = (String)reportDataSource;
				inputType = INPUT_TYPE.DB;
			} else if (reportDataSource instanceof JRDataSource) {
				jrds = (JRDataSource) reportDataSource;
				inputType = INPUT_TYPE.JRD;
			}
		}
		
		// safety
		relativeReportsDir = getCheckedRelativeReportsPath(relativeReportsDir);
		relativeExtraDirs = getCheckedExtraDirectoriesRelativePath(relativeExtraDirs);

		boolean serviceSet = false;
		if (JasperReportsProvider.jasperReportsLocalService.get() == null) {
			serviceSet = true;
			JasperReportsProvider.jasperReportsLocalService.set(this);
		}

		boolean clientIdSet = false; //clientId setting for the server threadLocal
		if (JasperReportsProvider.jasperReportsLocalClientID.get() == null) {
			clientIdSet = true;
			JasperReportsProvider.jasperReportsLocalClientID.set(clientID);
		}
		
		try {
			Debug.trace("JasperTrace: Directory: " + relativeReportsDir);
			
			JasperPrintResult result = null;
			JasperReport jasperReport = getJasperReport(clientID, reportName, relativeReportsDir);
			
			if (INPUT_TYPE.DB.equalsIgnoreCase(inputType)) {
				dbalias = (String) reportDataSource;
				Debug.trace("JasperTrace: getconnection for: " + dbalias);
				conn = application.getDBServerConnection(dbalias, txid);
				if (conn == null) {
					throw new IllegalArgumentException("No connection returned for database: " + dbalias);
				}
				// FIXME find a better solution; using the connection twice is ugly
				result = JasperReportRunner.getJasperPrint(inputType, conn, conn, jasperReport, parameters, relativeReportsDir, relativeExtraDirs);
			}		
			else if (INPUT_TYPE.JRD.equalsIgnoreCase(inputType)) {
				dataJRSource = (JRDataSource) reportDataSource;
				result = JasperReportRunner.getJasperPrint(inputType, null, dataJRSource, jasperReport, parameters, relativeReportsDir, relativeExtraDirs);
			}
			else if (INPUT_TYPE.XML.equalsIgnoreCase(inputType)) {
				dataStrSource = (String) reportDataSource;
				byte[] bytes = dataStrSource.getBytes("UTF-8");
				dataXMLSource = new JRXmlDataSource(new ByteArrayInputStream(bytes), inputOptions);
				result = JasperReportRunner.getJasperPrint(inputType, null, dataXMLSource, jasperReport, parameters, relativeReportsDir, relativeExtraDirs);
			} else if (INPUT_TYPE.CSV.equalsIgnoreCase(inputType)) {
				dataStrSource = (String) reportDataSource;
				byte[] bytes = dataStrSource.getBytes("UTF-8");
				dataCSVSource = new JRCsvDataSource(new ByteArrayInputStream(bytes));
				inputOptions = (inputOptions == null) ? "," : inputOptions;
				dataCSVSource.setFieldDelimiter(inputOptions.charAt(0));
				// dataCSVSource.setFieldDelimiter(',');
				dataCSVSource.setRecordDelimiter("\n");
				dataCSVSource.setUseFirstRowAsHeader(true);
				result = JasperReportRunner.getJasperPrint(inputType, null, dataCSVSource, jasperReport, parameters, relativeReportsDir, relativeExtraDirs);
			} else {
				
				// no input type specified (legacy behavior)
				if (dbalias != null) {
					Debug.trace("JasperTrace: getconnection for: " + dbalias);
					conn = application.getDBServerConnection(dbalias, txid);
					if (conn == null) {
						throw new IllegalArgumentException("No connection returned for database: " + dbalias);
					}
				}
				result = JasperReportRunner.getJasperPrint(null, conn, jrds, jasperReport, parameters, relativeReportsDir, relativeExtraDirs);
			}
				
			return result;
			
		} catch (ClassCastException classCastException) {
			
			String exceptionMessage = "";
			if (inputType != null) {
				exceptionMessage = "Input type " + inputType + " has been used with an incorrect datasource of type: " + reportDataSource.getClass();
			} else {
				exceptionMessage = classCastException.getMessage();
			}
			Debug.error(classCastException);
			throw new Exception(exceptionMessage);
			
		} finally {
			if (conn != null)
				if (txid != null) {
					Utils.releaseConnection(conn);
				} else {
					Utils.closeConnection(conn);
				}
				
			if (serviceSet) {
				JasperReportsProvider.jasperReportsLocalService.set(null);
			}
			
			if (clientIdSet) {
				JasperReportsProvider.jasperReportsLocalClientID.set(null);
			}
		}
	}
	
	@Override
	public void cleanupJasperPrint(GarbageMan garbageMan) {
		garbageMan.cleanup();
	}
	
}
