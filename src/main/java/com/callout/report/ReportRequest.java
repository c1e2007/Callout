package com.callout.report;

import com.callout.capture.CaptureSnapshot;
import com.callout.editor.Annotation;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class ReportRequest
{
	public final CaptureSnapshot snapshot;
	public final List<Annotation> annotations;
	public final String title;
	public final String category;
	public final String priority;
	public final Map<String, Object> extra;
	public final List<String> tags;

	public ReportRequest(CaptureSnapshot snapshot, List<Annotation> annotations, String title, String category, String priority)
	{
		this(snapshot, annotations, title, category, priority, Collections.emptyMap(), Collections.emptyList());
	}

	public ReportRequest(CaptureSnapshot snapshot, List<Annotation> annotations, String title, String category, String priority,
		Map<String, Object> extra, List<String> tags)
	{
		this.extra = extra;
		this.tags = tags;
		this.snapshot = snapshot;
		this.annotations = annotations;
		this.title = title;
		this.category = category;
		this.priority = priority;
	}
}
