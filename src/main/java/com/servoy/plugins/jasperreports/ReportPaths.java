/*
 * ============================================================================
 * GNU Lesser General Public License
 * ============================================================================
 *
 * Servoy - Smart Technology For Smart Clients.
 * Copyright (C) 1997-2026 Servoy BV http://www.servoy.com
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
package com.servoy.plugins.jasperreports;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Resolves file names that come from a client (report names, file names, sub directories) against one of the
 * directories configured on the server, and refuses everything that would end up outside that directory.
 * 
 * All checks work on canonical paths, so ".." segments and symbolic links are resolved before the
 * containment check, and the check is done per path segment (a sibling directory that only shares a
 * name prefix, like "reports_old" next to "reports", is not inside "reports").
 */
public final class ReportPaths
{
	private ReportPaths()
	{
	}

	/**
	 * Resolve a client supplied name inside a base directory; same as {@link #resolveInside(String, String, String)}
	 * with the base directory as the root for absolute names.
	 */
	public static File resolveInside(String baseDir, String name) throws IOException
	{
		return resolveInside(baseDir, name, baseDir);
	}

	/**
	 * Resolve a client supplied name inside a base directory.
	 * 
	 * <ul>
	 * <li>A relative name is resolved against the base directory and must stay inside it.</li>
	 * <li>An absolute name is accepted when it lies inside the root directory (typically the server side reports
	 * directory, while the base directory can be a client set sub directory of it). This keeps solutions working
	 * that pass the full path of a report that is in the reports directory.</li>
	 * <li>A name that starts with a separator but is not inside the root directory (like "/subdir/report.jrxml", as
	 * used in the documentation samples) is taken relative to the base directory.</li>
	 * </ul>
	 * Everything else is refused.
	 * 
	 * @param baseDir the directory relative names are resolved against and must stay in
	 * @param name the client supplied name
	 * @param absoluteRoot the directory absolute names must be inside of; null means the base directory
	 * 
	 * @return the canonical file
	 * 
	 * @throws IOException when the paths cannot be canonicalized
	 * @throws SecurityException when the name resolves to a location outside the allowed directory
	 */
	public static File resolveInside(String baseDir, String name, String absoluteRoot) throws IOException
	{
		if (baseDir == null) throw new SecurityException("No base directory configured");
		if (name == null) throw new SecurityException("No file name given");

		// Servoy solutions use both / and \ as separator, also when the server runs on unix
		name = name.replace('\\', '/');

		Path base = new File(baseDir).getCanonicalFile().toPath().normalize();
		Path root = absoluteRoot == null ? base : new File(absoluteRoot).getCanonicalFile().toPath().normalize();
		File candidate = new File(name);
		if (candidate.isAbsolute())
		{
			Path absolute = candidate.getCanonicalFile().toPath().normalize();
			if (absolute.startsWith(root)) return absolute.toFile();
			if (!startsWithSeparator(name)) throw new SecurityException("'" + name + "' is not inside the allowed directory");
		}
		// the check is done on the normalized canonical path, so ".." and links can not escape the base directory
		Path resolved = new File(base.toFile(), stripLeadingSeparators(name)).getCanonicalFile().toPath().normalize();
		if (!resolved.startsWith(base))
		{
			throw new SecurityException("'" + name + "' is not inside the allowed directory");
		}
		return resolved.toFile();
	}

	/**
	 * @return true when the (canonical) file is the base directory itself or lies below it
	 */
	public static boolean isInside(File canonicalBase, File canonicalFile)
	{
		Path base = canonicalBase.toPath().normalize();
		Path file = canonicalFile.toPath().normalize();
		return file.startsWith(base);
	}

	private static boolean startsWithSeparator(String name)
	{
		return name.startsWith("/") || name.startsWith("\\");
	}

	private static String stripLeadingSeparators(String name)
	{
		int i = 0;
		while (i < name.length() && (name.charAt(i) == '/' || name.charAt(i) == '\\'))
		{
			i++;
		}
		return name.substring(i);
	}
}
