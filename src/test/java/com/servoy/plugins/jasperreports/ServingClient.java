package com.servoy.plugins.jasperreports;

import com.servoy.j2db.plugins.IClientPluginAccess;

/**
 * The NG client access has serveResource and showURL as public methods (JasperReportsWebViewer calls them by
 * reflection); this lets a Mockito mock offer them.
 */
abstract class ServingClient implements IClientPluginAccess
{
	public abstract String serveResource(String file, byte[] bytes, String mimeType);

	public abstract boolean showURL(String url, String target, String targetOptions, int timeout);
}
