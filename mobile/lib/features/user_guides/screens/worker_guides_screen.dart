import 'package:cani/app/cani_tokens.dart';
import 'package:flutter/material.dart';

import '../data/worker_guides.dart';
import '../models/worker_guide.dart';

class WorkerGuidesScreen extends StatelessWidget {
  const WorkerGuidesScreen({super.key});

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;

    return Scaffold(
      appBar: AppBar(title: const Text('Hướng dẫn sử dụng')),
      backgroundColor: cani.canvas,
      body: SafeArea(
        child: ListView.separated(
          padding: const EdgeInsets.all(16),
          itemCount: workerGuides.length,
          separatorBuilder: (_, _) => const SizedBox(height: 8),
          itemBuilder: (context, index) {
            final guide = workerGuides[index];
            return Card(
              margin: EdgeInsets.zero,
              color: cani.surface,
              child: ListTile(
                leading: Icon(Icons.menu_book_outlined, color: cani.brand),
                title: Text(guide.title),
                subtitle: Text(guide.summary),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () => Navigator.of(context).push<void>(
                  MaterialPageRoute(
                    builder: (_) => WorkerGuideArticleScreen(guide: guide),
                  ),
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}

class WorkerGuideArticleScreen extends StatelessWidget {
  const WorkerGuideArticleScreen({super.key, required this.guide});

  final WorkerGuide guide;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final cani = theme.cani;
    final bodyStyle = theme.textTheme.bodyMedium?.copyWith(
      color: cani.textBody,
      height: 1.55,
    );

    return Scaffold(
      appBar: AppBar(title: const Text('Hướng dẫn sử dụng')),
      backgroundColor: cani.canvas,
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 16, 20, 24),
          children: [
            Semantics(
              header: true,
              child: Text(guide.title, style: theme.textTheme.headlineSmall),
            ),
            const SizedBox(height: 8),
            Text(guide.summary, style: bodyStyle),
            const SizedBox(height: 24),
            _GuideSection(
              title: 'Trước khi bắt đầu',
              child: Text(guide.before, style: bodyStyle),
            ),
            const SizedBox(height: 20),
            _GuideSection(
              title: 'Các bước thực hiện',
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  for (final (index, step) in guide.steps.indexed)
                    Padding(
                      padding: const EdgeInsets.only(bottom: 8),
                      child: Text('${index + 1}. $step', style: bodyStyle),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 12),
            _GuideSection(
              title: 'Kết quả cần kiểm tra',
              child: Text(guide.result, style: bodyStyle),
            ),
            const SizedBox(height: 20),
            DecoratedBox(
              decoration: BoxDecoration(
                color: cani.brandSoft,
                borderRadius: BorderRadius.circular(12),
              ),
              child: Padding(
                padding: const EdgeInsets.all(14),
                child: _GuideSection(
                  title: 'Nếu gặp vướng mắc',
                  child: Text(guide.troubleshooting, style: bodyStyle),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _GuideSection extends StatelessWidget {
  const _GuideSection({required this.title, required this.child});

  final String title;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Semantics(
          header: true,
          child: Text(title, style: Theme.of(context).textTheme.titleMedium),
        ),
        const SizedBox(height: 6),
        child,
      ],
    );
  }
}
