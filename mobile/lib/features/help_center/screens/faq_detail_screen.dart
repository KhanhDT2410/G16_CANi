import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:url_launcher/url_launcher.dart';

import 'package:cani/core/constants/api_constants.dart';
import 'package:cani/features/help_center/data/help_center_repository.dart';
import 'package:cani/features/help_center/models/help_center_models.dart';
import 'package:cani/features/help_center/providers/help_center_providers.dart';
import 'package:cani/features/help_center/utils/faq_html_formatter.dart';

/// Màn hình chi tiết câu hỏi thường gặp (FAQ) khi người dùng bấm vào một mục câu hỏi.
class FaqDetailScreen extends ConsumerStatefulWidget {
  final FaqItemModel faq;

  const FaqDetailScreen({
    super.key,
    required this.faq,
  });

  @override
  ConsumerState<FaqDetailScreen> createState() => _FaqDetailScreenState();
}

class _FaqDetailScreenState extends ConsumerState<FaqDetailScreen> {
  late FaqItemModel _faq;
  bool _isRefreshing = false;

  @override
  void initState() {
    super.initState();
    _faq = widget.faq;
    _loadLatestDetail();
  }

  Future<void> _loadLatestDetail() async {
    if (_faq.id.isEmpty) return;
    setState(() => _isRefreshing = true);
    try {
      final latest = await ref.read(helpCenterRepositoryProvider).fetchFaqDetail(_faq.id);
      if (!mounted) return;
      setState(() {
        _faq = latest;
        _isRefreshing = false;
      });
      ref.invalidate(faqsListProvider);
    } catch (_) {
      if (mounted) {
        setState(() => _isRefreshing = false);
      }
    }
  }

  String _resolveMediaUrl(String raw) {
    final trimmed = raw.trim();
    if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
      return trimmed;
    }
    return '${ApiConstants.baseUrl}$trimmed';
  }

  Future<void> _openAttachment(String rawUrl) async {
    final uri = Uri.tryParse(_resolveMediaUrl(rawUrl));
    if (uri == null) return;
    if (await canLaunchUrl(uri)) {
      await launchUrl(uri, mode: LaunchMode.externalApplication);
    }
  }

  @override
  Widget build(BuildContext context) {
    final cleanSummary = FaqHtmlFormatter.stripHtmlToPlainText(_faq.summary ?? '');

    return Scaffold(
      backgroundColor: const Color(0xFFF8FAFC),
      appBar: AppBar(
        title: const Text(
          'Chi tiết câu hỏi',
          style: TextStyle(
            fontWeight: FontWeight.w800,
            fontSize: 17,
            color: Color(0xFF0F172A),
          ),
        ),
        backgroundColor: Colors.white,
        elevation: 0,
        scrolledUnderElevation: 0,
        leading: IconButton(
          icon: const Icon(Icons.arrow_back_rounded, color: Color(0xFF0F172A)),
          onPressed: () => Navigator.pop(context),
        ),
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 14, 16, 32),
          children: [
            Container(
              padding: const EdgeInsets.all(16),
              decoration: BoxDecoration(
                color: Colors.white,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: const Color(0xFFE2E8F0)),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                        decoration: BoxDecoration(
                          color: const Color(0xFFEFF6FF),
                          borderRadius: BorderRadius.circular(6),
                        ),
                        child: Text(
                          _faq.categoryLabel,
                          style: const TextStyle(
                            fontSize: 11,
                            fontWeight: FontWeight.w700,
                            color: Color(0xFF1D4ED8),
                          ),
                        ),
                      ),
                      const SizedBox(width: 10),
                      if (_faq.viewCount > 0)
                        Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            const Icon(Icons.visibility_outlined, size: 14, color: Color(0xFF94A3B8)),
                            const SizedBox(width: 4),
                            Text(
                              '${_faq.viewCount} lượt xem',
                              style: const TextStyle(fontSize: 11.5, color: Color(0xFF64748B)),
                            ),
                          ],
                        ),
                      const Spacer(),
                      if (_isRefreshing)
                        const SizedBox(
                          width: 14,
                          height: 14,
                          child: CircularProgressIndicator(strokeWidth: 2),
                        ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  Text(
                    FaqHtmlFormatter.stripHtmlToPlainText(_faq.question),
                    style: const TextStyle(
                      fontSize: 16.5,
                      fontWeight: FontWeight.w800,
                      color: Color(0xFF0F172A),
                      height: 1.4,
                    ),
                  ),
                  if (cleanSummary.isNotEmpty) ...[
                    const SizedBox(height: 14),
                    Container(
                      width: double.infinity,
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: const Color(0xFFEFF6FF),
                        borderRadius: BorderRadius.circular(10),
                        border: Border.all(color: const Color(0xFFBFDBFE)),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Text(
                            'Tóm tắt nhanh',
                            style: TextStyle(
                              fontSize: 11.5,
                              fontWeight: FontWeight.w800,
                              color: Color(0xFF1E40AF),
                            ),
                          ),
                          const SizedBox(height: 4),
                          Text(
                            cleanSummary,
                            style: const TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w600,
                              color: Color(0xFF1E3A8A),
                              height: 1.45,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                  const Padding(
                    padding: EdgeInsets.symmetric(vertical: 14),
                    child: Divider(height: 1, color: Color(0xFFF1F5F9)),
                  ),
                  FaqRichHtmlText(
                    html: _faq.answer,
                    style: const TextStyle(
                      fontSize: 14,
                      color: Color(0xFF334155),
                      height: 1.6,
                    ),
                  ),
                  if (_faq.imageUrl != null && _faq.imageUrl!.trim().isNotEmpty) ...[
                    const SizedBox(height: 16),
                    ClipRRect(
                      borderRadius: BorderRadius.circular(10),
                      child: Image.network(
                        _resolveMediaUrl(_faq.imageUrl!),
                        fit: BoxFit.cover,
                        errorBuilder: (context, error, stackTrace) => const SizedBox.shrink(),
                      ),
                    ),
                  ],
                  if (_faq.attachmentUrl != null && _faq.attachmentUrl!.trim().isNotEmpty) ...[
                    const SizedBox(height: 14),
                    InkWell(
                      onTap: () => _openAttachment(_faq.attachmentUrl!),
                      borderRadius: BorderRadius.circular(10),
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                        decoration: BoxDecoration(
                          color: const Color(0xFFF8FAFC),
                          borderRadius: BorderRadius.circular(10),
                          border: Border.all(color: const Color(0xFFE2E8F0)),
                        ),
                        child: Row(
                          children: [
                            const Icon(Icons.attach_file_rounded, size: 18, color: Color(0xFF0066FF)),
                            const SizedBox(width: 8),
                            Expanded(
                              child: Text(
                                _faq.attachmentName?.trim().isNotEmpty == true
                                    ? _faq.attachmentName!.trim()
                                    : 'Tài liệu đính kèm',
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                  fontSize: 13,
                                  fontWeight: FontWeight.w600,
                                  color: Color(0xFF0066FF),
                                ),
                              ),
                            ),
                            const Icon(Icons.open_in_new_rounded, size: 16, color: Color(0xFF64748B)),
                          ],
                        ),
                      ),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}
