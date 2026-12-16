import 'package:cani/features/help_center/data/help_center_repository.dart';
import 'package:cani/features/help_center/models/help_center_models.dart';
import 'package:cani/features/help_center/providers/help_center_providers.dart';
import 'package:cani/features/help_center/screens/faq_detail_screen.dart';
import 'package:cani/features/help_center/screens/help_center_screen.dart';
import 'package:cani/features/help_center/utils/faq_html_formatter.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeHelpCenterRepository extends HelpCenterRepository {
  _FakeHelpCenterRepository(this._faq) : super(Dio());

  final FaqItemModel _faq;
  int detailFetchCount = 0;

  @override
  Future<List<FaqItemModel>> fetchFaqs({
    String? category,
    String targetRole = 'WORKER',
  }) async =>
      [_faq];

  @override
  Future<FaqItemModel> fetchFaqDetail(String id) async {
    detailFetchCount++;
    return FaqItemModel(
      id: _faq.id,
      category: _faq.category,
      question: _faq.question,
      summary: _faq.summary,
      answer: _faq.answer,
      viewCount: _faq.viewCount + 1,
    );
  }

  @override
  Future<List<SupportTicketModel>> fetchMyTickets() async => const [];
}

void main() {
  const sampleHtml =
      '<b><span style="color: rgb(34, 34, 34); font-family: Arial, &quot;Segoe UI&quot;, sans-serif;">'
      'Đáng chú ý, giá dầu diesel tại Việt Nam hiện thấp hơn.</span>'
      '<a href="https://dantri.com.vn/test" data-track-content="" style="--tw-border-spacing-x: 0;">Xem chi tiết</a></b>'
      '<ul><li>Bước 1: Kiểm tra tài khoản</li><li>Bước 2: Gửi hỗ trợ</li></ul>';

  test('FaqHtmlFormatter removes raw HTML tags, inline CSS and decodes entities', () {
    final plain = FaqHtmlFormatter.stripHtmlToPlainText(sampleHtml);

    expect(plain, contains('Đáng chú ý, giá dầu diesel tại Việt Nam hiện thấp hơn.'));
    expect(plain, contains('Xem chi tiết'));
    expect(plain, contains('• Bước 1: Kiểm tra tài khoản'));
    expect(plain, contains('• Bước 2: Gửi hỗ trợ'));
    expect(plain, isNot(contains('<span')));
    expect(plain, isNot(contains('rgb(34')));
    expect(plain, isNot(contains('&quot;')));
    expect(plain, isNot(contains('--tw-border-spacing-x')));
  });

  testWidgets('Tapping FAQ item navigates to FaqDetailScreen and renders clean text instead of expanding inline', (
    tester,
  ) async {
    const faq = FaqItemModel(
      id: 'faq-1',
      category: 'ACCOUNT',
      question: 'Làm sao để xác minh tài khoản?',
      summary: 'Hướng dẫn nhanh về định danh tài khoản',
      answer: sampleHtml,
      viewCount: 5,
    );
    final fakeRepo = _FakeHelpCenterRepository(faq);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          helpCenterRepositoryProvider.overrideWithValue(fakeRepo),
          faqsListProvider.overrideWith((ref) async => [faq]),
          myTicketsProvider.overrideWith((ref) async => const []),
        ],
        child: const MaterialApp(home: HelpCenterScreen()),
      ),
    );
    await tester.pumpAndSettle();

    // Không có ExpansionTile xổ xuống trong màn hình danh sách
    expect(find.byType(ExpansionTile), findsNothing);
    expect(find.textContaining('<span'), findsNothing);

    final faqTitleFinder = find.text('Làm sao để xác minh tài khoản?');
    expect(faqTitleFinder, findsOneWidget);

    await tester.ensureVisible(faqTitleFinder);
    await tester.tap(faqTitleFinder);
    await tester.pumpAndSettle();

    // Đã điều hướng sang màn hình chi tiết mới
    expect(find.byType(FaqDetailScreen), findsOneWidget);
    expect(find.text('Chi tiết câu hỏi'), findsOneWidget);
    expect(fakeRepo.detailFetchCount, 1);

    // Hiển thị nội dung đã làm sạch HTML, tuyệt đối không lộ tag thô
    expect(find.textContaining('Tóm tắt nhanh'), findsOneWidget);
    expect(
      find.textContaining('Đáng chú ý, giá dầu diesel tại Việt Nam hiện thấp hơn.', findRichText: true),
      findsOneWidget,
    );
    expect(find.textContaining('<span', findRichText: true), findsNothing);
    expect(find.textContaining('--tw-border-spacing-x', findRichText: true), findsNothing);
  });
}
