import 'package:cani/app/home_screen.dart';
import 'package:cani/app/cani_tokens.dart';
import 'package:cani/app/theme.dart';
import 'package:cani/features/job_proposals/data/proposal_repository.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_proposals/screens/rate_eo_screen.dart';
import 'package:cani/features/job_proposals/screens/shift_completion_summary_screen.dart';
import 'package:cani/features/job_proposals/screens/shift_detail_execution_screen.dart';
import 'package:cani/features/job_proposals/screens/shift_payment_screen.dart';
import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

class _FakeProposalRepository extends ProposalRepository {
  final List<ShiftAssignmentItem> items;
  bool submitReviewCalled = false;

  _FakeProposalRepository(this.items) : super(Dio());

  @override
  Future<List<ShiftAssignmentItem>> fetchAssignments({String? token}) async => items;

  @override
  Future<List<ShiftChecklistItem>> fetchChecklist(String assignmentId, {String? token}) async => const [];

  @override
  Future<bool> submitReview({
    required String assignmentId,
    required int rating,
    required int criteriaWorkEnvironment,
    required int criteriaSupport,
    required int criteriaPaymentTiming,
    required String comment,
    required List<String> tags,
    String? token,
  }) async {
    submitReviewCalled = true;
    return true;
  }
}

ShiftAssignmentItem _buildAssignment({
  String status = 'COMPLETED',
  bool eoConfirmed = true,
  String paymentStatus = 'CONFIRMED_FULL',
  String? workerConfirmStatus = 'RECEIVED_FULL',
  double hourlyWage = 50000,
  double allowance = 30000,
  double emergencyBonus = 20000,
  double totalPay = 250000,
  double? plannedTotalPay = 250000,
  double? actualTotalPay,
  double declaredAmount = 250000,
  DateTime? startTime,
  DateTime? endTime,
  DateTime? checkinTime,
  DateTime? checkoutTime,
  bool includeCheckout = true,
  double? hoursWorked = 4.0,
  bool spExperienceAwarded = true,
  String? performedSkillName = 'Điều phối sự kiện',
  int? eoRating = 5,
  String? eoReviewComment = 'Nhân sự nhiệt tình, đúng giờ.',
  bool? hasWorkerReviewed = true,
}) {
  final start = startTime ?? DateTime(2026, 11, 20, 8, 0);
  final end = endTime ?? DateTime(2026, 11, 20, 12, 0);
  return ShiftAssignmentItem(
    assignmentId: 'assign-sum-1',
    shiftId: 'shift-sum-1',
    eventId: 'evt-sum-1',
    eventName: 'Hội nghị Công nghệ 2026',
    eoName: 'Công ty Sự kiện ABC',
    venueAddress: 'Trung tâm Hội nghị Quốc gia',
    jobType: 'Điều phối viên',
    startTime: start,
    endTime: end,
    hourlyWage: hourlyWage,
    allowance: allowance,
    emergencyBonus: emergencyBonus,
    totalPay: totalPay,
    plannedTotalPay: plannedTotalPay,
    actualTotalPay: actualTotalPay,
    status: status,
    eoConfirmed: eoConfirmed,
    paymentStatus: paymentStatus,
    declaredAmount: declaredAmount,
    workerConfirmStatus: workerConfirmStatus,
    checkinTime: checkinTime ?? DateTime(2026, 11, 20, 8, 5),
    checkoutTime: includeCheckout ? (checkoutTime ?? DateTime(2026, 11, 20, 12, 5)) : null,
    hoursWorked: hoursWorked,
    spExperienceAwarded: spExperienceAwarded,
    performedSkillName: performedSkillName,
    eoRating: eoRating,
    eoReviewComment: eoReviewComment,
    hasWorkerReviewed: hasWorkerReviewed,
  );
}

void main() {
  group('ShiftAssignmentItem helpers & UC-85 fields', () {
    test('fromJson parses allowance, plannedTotalPay, actualTotalPay, spExperienceAwarded', () {
      final item = ShiftAssignmentItem.fromJson({
        'assignmentId': 'a1',
        'shiftId': 's1',
        'eventId': 'e1',
        'eventName': 'Sự kiện A',
        'venueAddress': 'Hà Nội',
        'jobType': 'Lễ tân',
        'startTime': '2026-11-20T08:00:00Z',
        'endTime': '2026-11-20T12:00:00Z',
        'hourlyWage': 50000,
        'allowance': 25000,
        'emergencyBonus': 15000,
        'totalPay': 240000,
        'plannedTotalPay': 240000,
        'actualTotalPay': 265000,
        'spExperienceAwarded': true,
        'status': 'COMPLETED',
        'paymentStatus': 'CONFIRMED_FULL',
        'declaredAmount': 265000,
      });

      expect(item.allowance, 25000.0);
      expect(item.plannedTotalPay, 240000.0);
      expect(item.actualTotalPay, 265000.0);
      expect(item.spExperienceAwarded, isTrue);
      expect(item.plannedHours, 4.0);
      expect(item.resolveActualPay(), 265000.0);
    });

    test('resolveEffectiveHours and resolveActualPay handle checkin fallback and minimum clamp', () {
      final start = DateTime(2026, 11, 20, 8, 0);
      final end = DateTime(2026, 11, 20, 8, 30); // 30 mins -> plannedHours clamps to 1.0
      final item = _buildAssignment(
        startTime: start,
        endTime: end,
        checkinTime: DateTime(2026, 11, 20, 8, 0),
        includeCheckout: false,
        hoursWorked: null,
        actualTotalPay: null,
        hourlyWage: 60000,
        allowance: 10000,
        emergencyBonus: 5000,
      );

      expect(item.plannedHours, 1.0);
      expect(item.resolveEffectiveHours(now: DateTime(2026, 11, 20, 8, 10)), 0.5);
      expect(item.resolveEffectiveHours(now: DateTime(2026, 11, 20, 10, 15)), 2.25);
      // 60000 * 2.25 + 10000 + 5000 = 150000
      expect(item.resolveActualPay(now: DateTime(2026, 11, 20, 10, 15)), 150000.0);
    });
  });

  testWidgets('ShiftCompletionSummaryScreen displays full shift summary, two-way reviews, and handles navigation buttons', (tester) async {
    final completedAssignment = _buildAssignment();
    final container = ProviderContainer();
    addTearDown(container.dispose);

    bool? poppedResult;

    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: container,
        child: MaterialApp(
          home: Builder(
            builder: (rootCtx) => Scaffold(
              body: ElevatedButton(
                onPressed: () {
                  Navigator.push(
                    rootCtx,
                    MaterialPageRoute(
                      builder: (detailCtx) => Scaffold(
                        body: ElevatedButton(
                          onPressed: () async {
                            poppedResult = await Navigator.push<bool>(
                              detailCtx,
                              MaterialPageRoute(
                                builder: (_) => ShiftCompletionSummaryScreen(
                                  assignment: completedAssignment,
                                  checkoutHoursWorked: 4.0,
                                  workerSubmittedRating: 5,
                                ),
                              ),
                            );
                          },
                          child: const Text('Mở tổng kết'),
                        ),
                      ),
                    ),
                  );
                },
                child: const Text('Trang chủ ca làm'),
              ),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Trang chủ ca làm'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Mở tổng kết'));
    await tester.pumpAndSettle();

    expect(find.text('Hoàn thành ca làm việc!'), findsOneWidget);
    expect(find.text('Bạn đã hoàn tất trọn vẹn quy trình 6/6 bước'), findsOneWidget);
    expect(find.text('Điều phối viên'), findsOneWidget);
    expect(find.text('Hội nghị Công nghệ 2026'), findsOneWidget);
    expect(find.text('Ngày tổ chức: 20/11/2026'), findsOneWidget);

    expect(find.text('08:05 → 12:05'), findsOneWidget);
    expect(find.text('4.0 giờ'), findsOneWidget);
    expect(find.text('Phụ cấp / Thưởng khẩn cấp'), findsOneWidget);
    expect(find.text('+50.000 đ'), findsOneWidget);
    expect(find.text('250.000 đ'), findsOneWidget);
    expect(find.text('Đã nhận đủ'), findsOneWidget);

    expect(find.text('+20 điểm kỹ năng đã được cộng'), findsOneWidget);
    expect(find.text('Kỹ năng thực hiện: Điều phối sự kiện'), findsOneWidget);
    expect(find.text('5/5 sao'), findsNWidgets(2));
    expect(find.text('"Nhân sự nhiệt tình, đúng giờ."'), findsOneWidget);

    // Test nút "Quay lại chi tiết ca"
    await tester.tap(find.text('Quay lại chi tiết ca'));
    await tester.pumpAndSettle();
    expect(poppedResult, isTrue);
    expect(find.text('Mở tổng kết'), findsOneWidget);

    // Mở lại để test nút "Về danh sách ca làm"
    await tester.tap(find.text('Mở tổng kết'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Về danh sách ca làm'));
    await tester.pumpAndSettle();

    expect(container.read(homeTabIndexProvider), 1);
    expect(find.text('Trang chủ ca làm'), findsOneWidget);
    expect(find.text('Hoàn thành ca làm việc!'), findsNothing);
  });

  testWidgets('ShiftCompletionSummaryScreen shows pending states when not yet settled or EO not yet rated', (tester) async {
    final pendingAssignment = _buildAssignment(
      paymentStatus: 'DECLARED_PENDING_WORKER',
      workerConfirmStatus: null,
      declaredAmount: 0,
      allowance: 0,
      emergencyBonus: 0,
      totalPay: 200000,
      spExperienceAwarded: false,
      performedSkillName: null,
      eoRating: null,
      eoReviewComment: null,
      hasWorkerReviewed: true,
    );

    await tester.pumpWidget(
      ProviderScope(
        child: MaterialApp(
          home: ShiftCompletionSummaryScreen(
            assignment: pendingAssignment,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Chờ đối soát'), findsOneWidget);
    expect(find.text('Ca phổ thông (không tính điểm kỹ năng chuyên môn)'), findsOneWidget);
    expect(find.text('Đã gửi đánh giá'), findsOneWidget);
    expect(find.text('Chờ Ban tổ chức đánh giá'), findsOneWidget);
    expect(find.text('Phụ cấp / Thưởng khẩn cấp'), findsNothing);
  });

  testWidgets('ShiftCompletionSummaryScreen shows waiting EO confirmation notice with 24h auto-award when SP not yet awarded', (tester) async {
    final waitingSpAssignment = _buildAssignment(
      eoConfirmed: false,
      spExperienceAwarded: false,
      performedSkillName: 'Phục vụ bàn',
    );

    await tester.pumpWidget(
      ProviderScope(
        child: MaterialApp(
          home: ShiftCompletionSummaryScreen(assignment: waitingSpAssignment),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Chờ Ban tổ chức xác nhận công (+20 điểm kỹ năng)'), findsOneWidget);
    expect(find.textContaining('tự động ghi nhận sau 24 giờ'), findsOneWidget);
  });

  for (final mode in [ThemeMode.light, ThemeMode.dark]) {
    testWidgets('Optional organizer rating stays legible and opens in ${mode.name} mode', (tester) async {
      final item = _buildAssignment(hasWorkerReviewed: false);
      await tester.pumpWidget(
        ProviderScope(
          overrides: [
            proposalRepositoryProvider.overrideWithValue(_FakeProposalRepository([item])),
          ],
          child: MaterialApp(
            theme: AppTheme.light,
            darkTheme: AppTheme.dark,
            themeMode: mode,
            home: ShiftCompletionSummaryScreen(assignment: item),
          ),
        ),
      );
      await tester.pumpAndSettle();

      final buttonFinder = find.widgetWithText(
        OutlinedButton,
        'Đánh giá Ban tổ chức (Không bắt buộc)',
      );
      final button = tester.widget<OutlinedButton>(buttonFinder);
      final cani = Theme.of(tester.element(buttonFinder)).cani;
      final text = tester.widget<Text>(find.descendant(
        of: buttonFinder,
        matching: find.text('Đánh giá Ban tổ chức (Không bắt buộc)'),
      ));
      final foreground = text.style?.color ?? button.style!.foregroundColor!.resolve({})!;
      final background = Color.alphaBlend(
        button.style!.backgroundColor!.resolve({})!,
        cani.surface,
      );
      final contrast = (foreground.computeLuminance() + 0.05) /
          (background.computeLuminance() + 0.05);
      expect(contrast > 1 ? contrast : 1 / contrast, greaterThanOrEqualTo(4.5));

      await tester.tap(buttonFinder);
      await tester.pumpAndSettle();
      expect(find.byType(RateEoScreen), findsOneWidget);
    });
  }

  testWidgets('RateEoScreen navigates via pushReplacement to ShiftCompletionSummaryScreen on submit', (tester) async {
    final item = _buildAssignment(hasWorkerReviewed: false, eoRating: null, eoReviewComment: null);
    final fakeRepo = _FakeProposalRepository([item]);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          proposalRepositoryProvider.overrideWithValue(fakeRepo),
        ],
        child: MaterialApp(
          home: RateEoScreen(
            assignment: item,
            checkoutHoursWorked: 4.5,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Gửi Đánh Giá & Hoàn Tất'));
    await tester.pumpAndSettle();

    expect(fakeRepo.submitReviewCalled, isTrue);
    expect(find.text('Hoàn thành ca làm việc!'), findsOneWidget);
    expect(find.text('4.5 giờ'), findsOneWidget);
    expect(find.text('5/5 sao'), findsOneWidget);
    expect(find.text('Đánh giá Ban tổ chức · Bước 6/6'), findsNothing);
  });

  testWidgets('ShiftPaymentScreen renders transparent UC-85 breakdown', (tester) async {
    final item = _buildAssignment(
      status: 'CHECKED_IN',
      includeCheckout: false,
      hoursWorked: null,
      checkinTime: DateTime.now().subtract(const Duration(hours: 2)),
      hourlyWage: 50000,
      allowance: 30000,
      emergencyBonus: 20000,
      totalPay: 250000,
      declaredAmount: 150000,
      paymentStatus: 'DECLARED_PENDING_WORKER',
      workerConfirmStatus: null,
    );

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          proposalRepositoryProvider.overrideWithValue(_FakeProposalRepository([item])),
        ],
        child: MaterialApp(
          home: ShiftPaymentScreen(assignment: item),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Đơn giá / giờ'), findsOneWidget);
    expect(find.text('50.000 đ/giờ'), findsOneWidget);
    expect(find.text('Thời gian làm thực tế'), findsOneWidget);
    expect(find.textContaining('tạm tính từ lúc vào ca'), findsOneWidget);
    expect(find.text('Phụ cấp / Thưởng khẩn cấp'), findsOneWidget);
    expect(find.text('+50.000 đ'), findsOneWidget);
    expect(find.text('Thù lao thực tính theo giờ'), findsOneWidget);
    expect(find.text('Ban tổ chức khai báo thanh toán'), findsOneWidget);
  });

  testWidgets('ShiftDetailExecutionScreen shows XEM TỔNG KẾT HOÀN THÀNH CA when completed & reviewed', (tester) async {
    final reviewedItem = _buildAssignment(
      status: 'COMPLETED',
      hasWorkerReviewed: true,
    );
    final fakeRepo = _FakeProposalRepository([reviewedItem]);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          proposalRepositoryProvider.overrideWithValue(fakeRepo),
        ],
        child: MaterialApp(
          home: ShiftDetailExecutionScreen(assignment: reviewedItem),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('XEM TỔNG KẾT HOÀN THÀNH CA'), findsOneWidget);
    await tester.tap(find.text('XEM TỔNG KẾT HOÀN THÀNH CA'));
    await tester.pumpAndSettle();

    expect(find.text('Hoàn thành ca làm việc!'), findsOneWidget);
  });
}
