class WorkerGuide {
  const WorkerGuide({
    required this.title,
    required this.summary,
    required this.before,
    required this.steps,
    required this.result,
    required this.troubleshooting,
  });

  final String title;
  final String summary;
  final String before;
  final List<String> steps;
  final String result;
  final String troubleshooting;
}
