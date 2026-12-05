package com.servoy.plugins.jasperreports;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import net.sf.jasperreports.engine.JRTemplate;
import net.sf.jasperreports.engine.JasperReport;

/**
 * Reports call these static helpers in expressions while they are filled; they load the resource through the
 * service and client id that are set on the current thread.
 */
class JasperReportsResourceLoaderTest
{
	@AfterEach
	void clearThread()
	{
		JasperReportsProvider.jasperReportsLocalService.set(null);
		JasperReportsProvider.jasperReportsLocalClientID.set(null);
	}

	private static IJasperReportsService serviceOnThread()
	{
		IJasperReportsService service = mock(IJasperReportsService.class);
		JasperReportsProvider.jasperReportsLocalService.set(service);
		JasperReportsProvider.jasperReportsLocalClientID.set("client-1");
		return service;
	}

	@Test
	void withoutServiceOnTheThreadNothingIsLoaded() throws Exception
	{
		assertNull(JasperReportsResourceLoader.loadImage("logo.png"));
		assertNull(JasperReportsResourceLoader.loadReport("sub.jasper"));
		assertNull(JasperReportsResourceLoader.loadStyle("styles.jrtx"));
		// a service without a client id is not enough
		JasperReportsProvider.jasperReportsLocalService.set(mock(IJasperReportsService.class));
		assertNull(JasperReportsResourceLoader.loadImage("logo.png"));
	}

	@Test
	void loadsImage() throws Exception
	{
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), "png", png);
		IJasperReportsService service = serviceOnThread();
		when(service.loadImage("client-1", "logo.png")).thenReturn(png.toByteArray());
		Image image = JasperReportsResourceLoader.loadImage("logo.png");
		assertNotNull(image);
		assertEquals(3, image.getWidth(null));
	}

	@Test
	void loadsReportAndStyle() throws Exception
	{
		IJasperReportsService service = serviceOnThread();
		JasperReport report = mock(JasperReport.class);
		JRTemplate template = mock(JRTemplate.class);
		when(service.loadReport("client-1", "sub.jasper")).thenReturn(report);
		when(service.loadTemplate("client-1", "styles.jrtx")).thenReturn(template);
		assertSame(report, JasperReportsResourceLoader.loadReport("sub.jasper"));
		assertSame(template, JasperReportsResourceLoader.loadStyle("styles.jrtx"));
	}
}
