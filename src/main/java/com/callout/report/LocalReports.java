package com.callout.report;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;

/**
 * Writes a report's files to {@code <root>/<category>/<report id>/} on this computer.
 */
public final class LocalReports
{
	private final File root;

	public LocalReports(File root)
	{
		this.root = root;
	}

	public File save(ReportRequest request, Map<String, byte[]> files) throws IOException
	{
		File dir = new File(new File(root, Categories.folderName(request.category)), ReportExporter.reportId(request));
		if (!dir.isDirectory() && !dir.mkdirs())
		{
			throw new IOException("can't create " + dir);
		}
		for (Map.Entry<String, byte[]> e : files.entrySet())
		{
			Files.write(new File(dir, e.getKey()).toPath(), e.getValue());
		}
		return dir;
	}
}
