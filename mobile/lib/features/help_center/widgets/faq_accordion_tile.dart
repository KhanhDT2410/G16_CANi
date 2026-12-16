import 'package:flutter/material.dart';

import 'package:cani/features/help_center/models/help_center_models.dart';
import 'package:cani/features/help_center/utils/faq_html_formatter.dart';

/// Thẻ câu hỏi thường gặp dạng bấm để mở sang trang chi tiết (không xổ accordion).
class FaqAccordionTile extends StatelessWidget {
  final FaqItemModel faq;
  final VoidCallback? onTap;

  const FaqAccordionTile({
    super.key,
    required this.faq,
    this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final cleanQuestion = FaqHtmlFormatter.stripHtmlToPlainText(faq.question);
    final rawPreview = (faq.summary != null && faq.summary!.trim().isNotEmpty)
        ? faq.summary!
        : faq.answer;
    final cleanPreview = FaqHtmlFormatter.stripHtmlToPlainText(rawPreview);

    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: const Color(0xFFE2E8F0)),
        boxShadow: const [
          BoxShadow(
            color: Color(0x04000000),
            blurRadius: 4,
            offset: Offset(0, 1),
          ),
        ],
      ),
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(12),
        child: InkWell(
          borderRadius: BorderRadius.circular(12),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.center,
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        cleanQuestion,
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontSize: 13.5,
                          fontWeight: FontWeight.w700,
                          color: Color(0xFF0F172A),
                          height: 1.35,
                        ),
                      ),
                      if (cleanPreview.isNotEmpty) ...[
                        const SizedBox(height: 5),
                        Text(
                          cleanPreview,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            fontSize: 12,
                            color: Color(0xFF64748B),
                            height: 1.35,
                          ),
                        ),
                      ],
                      const SizedBox(height: 8),
                      Row(
                        children: [
                          Container(
                            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                            decoration: BoxDecoration(
                              color: const Color(0xFFF1F5F9),
                              borderRadius: BorderRadius.circular(4),
                            ),
                            child: Text(
                              faq.categoryLabel,
                              style: const TextStyle(
                                fontSize: 10.5,
                                fontWeight: FontWeight.w600,
                                color: Color(0xFF64748B),
                              ),
                            ),
                          ),
                          if (faq.viewCount > 0) ...[
                            const SizedBox(width: 8),
                            Text(
                              '${faq.viewCount} lượt xem',
                              style: const TextStyle(fontSize: 11, color: Color(0xFF94A3B8)),
                            ),
                          ],
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                const Icon(Icons.chevron_right_rounded, color: Color(0xFF94A3B8)),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
