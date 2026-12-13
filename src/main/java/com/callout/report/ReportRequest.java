package com.callout.report;

import com.callout.capture.CaptureSnapshot;
import com.callout.editor.Annotation;
import java.util.List;

public final class ReportRequest
{
	public final CaptureSnapshot snapshot;
	public final List<Annotation> annotations;
	public final String title;
	public final String category;
	public final String priority;

	public ReportRequest(CaptureSnapshot snapshot, List<Annotation> annotations, String title, String category, String priority)
	{
		this.snapshot = snapshot;
		this.annotations = annotations;
		this.title = title;
		this.category = category;
		this.priority = priority;
	}
}
