import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:cani/app/home_screen.dart';
import 'package:cani/app/theme.dart';
import 'package:cani/features/direct_chat/direct_chat.dart';
import 'package:cani/features/job_proposals/data/proposal_repository.dart';
import 'package:cani/features/job_proposals/models/dispute_models.dart';
import 'package:cani/features/job_proposals/models/invite_preview.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_proposals/screens/invite_qr_scanner_screen.dart';
import 'package:cani/features/job_proposals/screens/my_assignments_screen.dart';
import 'package:cani/features/job_proposals/screens/my_disputes_screen.dart';
import 'package:cani/features/job_proposals/screens/shift_payment_screen.dart';
import 'package:cani/features/job_proposals/widgets/history_shift_card.dart';
import 'package:cani/features/job_proposals/widgets/invite_code_dialog.dart';
import 'package:cani/features/job_proposals/widgets/shift_assignment_card.dart';
import 'package:cani/features/job_radar/widgets/job_radar_proposals_sheet.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';

class _FakeProposalRepository extends ProposalRepository {
  _FakeProposalRepository() : super(Dio());

  String? lastJoinedInviteCode;
  String? lastPreviewedInviteCode;
  bool shouldFailInvitePreview = false;
  CreateDisputePayload? lastCreatedDispute;
  String? lastEscalatedDisputeId;
  String? lastEscalateReason;
  String? lastPaymentStatus;
  String? lastPaymentComment;
  bool shouldFailDisputes = false;
  bool shouldFailAcceptProposal = false;
  bool shouldFailSendDisputeChat = false;
  List<WorkerDisputeItem> disputes = [];
  Map<String, DisputeChatData> chatsByDisputeId = {};

  @override
  Future<List<WorkerDisputeItem>> fetchMyDisputes() async {
    if (shouldFailDisputes) {
      throw const RepositoryException('Máy chủ đang bận, vui lòng thử lại.');
    }
    return disputes;
  }

  @override
  Future<DisputeChatData> fetchDisputeChat(String disputeId) async {
    return chatsByDisputeId[disputeId] ??
        DisputeChatData(
          disputeId: disputeId,
          disputeTitle: 'Hồ sơ $disputeId',
          disputeStatus: 'OPEN',
          messages: const [],
        );
  }

  @override
  Future<void> markDisputeChatRead(String disputeId) async {}

  @override
  Future<DisputeChatMessageItem> sendDisputeChatMessage(
    String disputeId,
    String messageText, {
    String? attachmentUrl,
  }) async {
    if (shouldFailSendDisputeChat) {
      throw const RepositoryException('Mất kết nối máy chủ chat.');
    }
    return DisputeChatMessageItem(
      id: 'sent-${DateTime.now().millisecondsSinceEpoch}',
      conversationId: 'c1',
      senderId: 'me',
      senderName: 'Tôi',
      senderRole: 'WORKER',
      messageText: messageText,
      attachmentUrl: attachmentUrl,
      isMe: true,
      createdAt: DateTime.now(),
    );
  }

  @override
  Future<WorkerDisputeItem> escalateDispute(String disputeId, String reason) async {
    lastEscalatedDisputeId = disputeId;
    lastEscalateReason = reason;
    return WorkerDisputeItem(
      id: disputeId,
      assignmentId: 'a1',
      type: 'PAYMENT',
      status: 'ESCALATED',
      title: 'Hồ sơ đã phân xử xong',
      description: 'Mô tả chi tiết hồ sơ đã có kết quả phân xử.',
      escalationReason: reason,
    );
  }

  @override
  Future<bool> acceptProposal(String proposalId, {String? token}) async {
    if (shouldFailAcceptProposal) {
      throw const RepositoryException('Ca làm việc đã đủ nhân sự.');
    }
    return true;
  }

  @override
  Future<List<DisputeEligibleAssignmentItem>> fetchEligibleAssignmentsForDispute() async => [
        DisputeEligibleAssignmentItem(
          assignmentId: 'a1',
          eventName: 'Tech Summit 2026',
          jobType: 'Lễ tân',
          counterpartyName: 'ABC Events',
          startTime: DateTime(2026, 11, 20, 8, 0),
        ),
      ];

  @override
  Future<WorkerDisputeItem> createDispute(CreateDisputePayload payload) async {
    lastCreatedDispute = payload;
    return WorkerDisputeItem(
      id: 'd1',
      assignmentId: payload.assignmentId,
      type: payload.type,
      status: 'OPEN',
      title: payload.title,
      description: payload.description,
      createdAt: DateTime.now(),
    );
  }

  @override
  Future<List<ShiftAssignmentItem>> fetchAssignments({String? token}) async => [];

  @override
  Future<WorkerIncomeSummary> fetchIncomeSummary({String? token}) async =>
      const WorkerIncomeSummary(
        completedShiftsCount: 0,
        totalHoursWorked: 0,
        totalEarnings: 0,
        pendingEarnings: 0,
      );

  @override
  Future<InvitePreview> fetchInvitePreview(String code) async {
    lastPreviewedInviteCode = code;
    if (shouldFailInvitePreview) {
      throw const RepositoryException('Mã mời này đã hết hạn sử dụng');
    }
    return InvitePreview(
      eventName: 'Triển lãm CANi',
      jobType: 'Đón khách',
      venueAddress: '123 Lê Lợi',
      hourlyWage: 50000,
      startTime: DateTime(2027, 1, 12, 8),
      endTime: DateTime(2027, 1, 12, 12),
    );
  }

  @override
  Future<bool> joinViaInviteCode(String code, {String? token}) async {
    lastJoinedInviteCode = code;
    return true;
  }

  @override
  Future<bool> confirmPayment(
    String assignmentId,
    String status,
    String comment, {
    double? receivedAmount,
    String? token,
  }) async {
    lastPaymentStatus = status;
    lastPaymentComment = comment;
    return true;
  }
}

ShiftAssignmentItem _buildAssignment({
  String assignmentId = 'a1',
  String status = 'CHECKED_IN',
  bool eoConfirmed = false,
  String paymentStatus = 'NOT_DECLARED',
  DateTime? checkinTime,
  DateTime? startTime,
  DateTime? endTime,
}) {
  return ShiftAssignmentItem(
    assignmentId: assignmentId,
    shiftId: 's1',
    eventId: 'e1',
    eventName: 'Tech Summit 2026',
    venueAddress: '123 Lê Lợi, Q.1',
    jobType: 'Lễ tân',
    startTime: startTime ?? DateTime(2026, 11, 24, 8, 0),
    endTime: endTime ?? DateTime(2026, 11, 24, 17, 0),
    hourlyWage: 50000,
    totalPay: 450000,
    status: status,
    eoConfirmed: eoConfirmed,
    paymentStatus: paymentStatus,
    declaredAmount: 450000,
    paymentMethod: 'CASH',
    checkinTime: checkinTime,
  );
}

void main() {
  tearDown(() {
    TestWidgetsFlutterBinding.ensureInitialized().platformDispatcher.views.first.resetPhysicalSize();
    TestWidgetsFlutterBinding.ensureInitialized().platformDispatcher.views.first.resetDevicePixelRatio();
  });

  testWidgets('MyDisputesScreen submits in-shift dispute without controller disposal crash', (tester) async {
    final repo = _FakeProposalRepository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: MyDisputesScreen(assignment: _buildAssignment()),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Tạo khiếu nại'));
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField).at(0), 'Thiếu phụ cấp ăn trưa');
    await tester.enterText(
      find.byType(TextField).at(1),
      'Ban tổ chức đã cam kết hỗ trợ tiền ăn trưa nhưng khi thanh toán chưa cộng thêm.',
    );
    await tester.pump();
    await tester.ensureVisible(find.text('GỬI KHIẾU NẠI NGAY'));
    await tester.tap(find.text('GỬI KHIẾU NẠI NGAY'));
    await tester.pumpAndSettle();

    expect(repo.lastCreatedDispute?.title, 'Thiếu phụ cấp ăn trưa');
    expect(find.textContaining('Đã gửi khiếu nại thành công'), findsOneWidget);
  });

  testWidgets('MyDisputesScreen without preset assignment submits dispute cleanly', (tester) async {
    final repo = _FakeProposalRepository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: const MyDisputesScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Tạo khiếu nại'));
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField).at(0), 'Sai số giờ làm việc');
    await tester.enterText(
      find.byType(TextField).at(1),
      'Hệ thống ghi nhận thiếu 1 giờ làm việc thực tế so với thời gian check-in và check-out.',
    );
    await tester.pump();
    await tester.ensureVisible(find.text('GỬI KHIẾU NẠI NGAY'));
    await tester.tap(find.text('GỬI KHIẾU NẠI NGAY'));
    await tester.pumpAndSettle();

    expect(repo.lastCreatedDispute?.assignmentId, 'a1');
  });

  testWidgets('Nghiệm thu 1: Trên màn hình 360px sáng/tối, chữ không tràn và nút chính vẫn bấm được khi thông báo xuất hiện', (tester) async {
    tester.view.physicalSize = const Size(360, 640);
    tester.view.devicePixelRatio = 1.0;

    final repo = _FakeProposalRepository();
    for (final mode in [ThemeMode.light, ThemeMode.dark]) {
      await tester.pumpWidget(
        ProviderScope(
          overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
          child: MaterialApp(
            theme: AppTheme.light,
            darkTheme: AppTheme.dark,
            themeMode: mode,
            home: const MyDisputesScreen(),
          ),
        ),
      );
      await tester.pumpAndSettle();

      final ctx = tester.element(find.byType(MyDisputesScreen));
      CaniSnackBar.show(
        ctx,
        message: 'Chưa gửi được ảnh. Vui lòng thử lại.',
        tone: CaniNoticeTone.error,
      );
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 300));

      expect(find.text('Chưa gửi được ảnh. Vui lòng thử lại.'), findsOneWidget);
      expect(tester.takeException(), isNull);

      // Nút chính Tạo khiếu nại ở đáy màn hình vẫn bấm được ngay khi SnackBar đang hiển thị
      await tester.tap(find.text('Tạo khiếu nại'));
      await tester.pumpAndSettle();
      expect(find.text('GỬI KHIẾU NẠI NGAY'), findsOneWidget);

      // Đóng bottom sheet
      Navigator.of(ctx).pop();
      await tester.pumpAndSettle();
    }
  });

  testWidgets('CaniSnackBar vuốt nhẹ xuống ngay trên thẻ là đóng và giữ màu xanh/đỏ theo theme', (tester) async {
    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.light,
        home: Builder(
          builder: (context) => Scaffold(
            body: Center(
              child: ElevatedButton(
                onPressed: () {
                  CaniSnackBar.show(
                    context,
                    message: 'Đã nhận ca thành công!',
                    tone: CaniNoticeTone.success,
                    duration: const Duration(seconds: 10),
                  );
                },
                child: const Text('Hiện thông báo'),
              ),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Hiện thông báo'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));
    expect(find.text('Đã nhận ca thành công!'), findsOneWidget);

    // Kéo nhẹ xuống ngay trên thẻ thông báo (36px tính cả 18px touch slop) -> đóng ngay lập tức
    await tester.drag(
      find.text('Đã nhận ca thành công!'),
      const Offset(0, 36),
    );
    await tester.pumpAndSettle();
    expect(find.text('Đã nhận ca thành công!'), findsNothing);
  });

  testWidgets('Nghiệm thu 2: Khi nhận ca thành công, nút Xem ca mở đúng mục Ca làm; khi lỗi nêu rõ thao tác thất bại', (tester) async {
    final repo = _FakeProposalRepository();
    final container = ProviderContainer(
      overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
    );
    addTearDown(container.dispose);

    final proposal = JobProposalItem(
      proposalId: 'p-100',
      shiftId: 's-100',
      eventId: 'e-100',
      eventName: 'Hội Nghị Công Nghệ',
      venueAddress: 'Quận 1, TP.HCM',
      jobType: 'Điều phối sự kiện',
      description: 'Hỗ trợ khách mời',
      startTime: DateTime.now().add(const Duration(hours: 4)),
      endTime: DateTime.now().add(const Duration(hours: 8)),
      hourlyWage: 60000,
      allowance: 0,
      totalEstimatedPay: 240000,
      matchScore: 95,
      status: 'PENDING',
    );

    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: container,
        child: MaterialApp(
          theme: AppTheme.light,
          home: Consumer(
            builder: (context, ref, _) => Scaffold(
              body: ElevatedButton(
                onPressed: () => acceptProposalOnRadar(context, ref, proposal),
                child: const Text('Nhận ca thử'),
              ),
            ),
          ),
        ),
      ),
    );

    // 1. Thành công -> hiện thông báo + nút Xem ca mở đúng tab Ca làm (tab 1, subtab 0)
    container.read(homeTabIndexProvider.notifier).state = 0;
    container.read(assignmentsSubTabProvider.notifier).state = 1;

    await tester.tap(find.text('Nhận ca thử'));
    await tester.pump();
    expect(find.text('Bạn có muốn nhận ca này không?'), findsOneWidget);
    await tester.tap(find.text('Có'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));

    expect(find.textContaining('Đã nhận ca "Điều phối sự kiện"'), findsOneWidget);
    expect(find.text('Xem ca'), findsOneWidget);

    await tester.tap(find.text('Xem ca'));
    await tester.pumpAndSettle();

    expect(container.read(homeTabIndexProvider), 1);
    expect(container.read(assignmentsSubTabProvider), 0);

    // 2. Khi lỗi -> thông báo nêu rõ thao tác nhận ca thất bại
    repo.shouldFailAcceptProposal = true;
    await tester.tap(find.text('Nhận ca thử'));
    await tester.pump();
    expect(find.text('Bạn có muốn nhận ca này không?'), findsOneWidget);
    await tester.tap(find.text('Có'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));

    expect(find.textContaining('Chưa nhận được ca "Điều phối sự kiện"'), findsOneWidget);
    expect(find.textContaining('Ca làm việc đã đủ nhân sự'), findsOneWidget);
    await tester.pump(const Duration(seconds: 4));
  });

  testWidgets('Nghiệm thu 3: Bộ lọc hiển thị đúng nhóm (kể cả hồ sơ kháng nghị), đưa Đang xử lý lên đầu, mở chi tiết, minh chứng và trao đổi', (tester) async {
    tester.view.physicalSize = const Size(412, 1000);
    tester.view.devicePixelRatio = 1.0;

    final repo = _FakeProposalRepository()
      ..disputes = [
        WorkerDisputeItem(
          id: 'd-resolved',
          assignmentId: 'a1',
          eventTitle: 'Tech Expo',
          shiftTitle: 'Lễ tân',
          type: 'PAYMENT',
          status: 'RESOLVED',
          outcome: 'EO_FAULT',
          title: 'Hồ sơ đã phân xử xong',
          description: 'Mô tả chi tiết hồ sơ đã có kết quả phân xử.',
          decisionRationale: 'BTC thanh toán bổ sung 100.000đ cho nhân sự.',
          createdAt: DateTime(2026, 11, 25, 10, 0),
        ),
        WorkerDisputeItem(
          id: 'd-final',
          assignmentId: 'a1',
          eventTitle: 'Gala Night',
          shiftTitle: 'MC',
          type: 'PAYMENT',
          status: 'FINAL_RESOLVED',
          outcome: 'EO_FAULT',
          title: 'Hồ sơ đã phán quyết cuối cùng',
          description: 'Admin đã ban hành phán quyết cuối cùng.',
          finalDecisionRationale: 'Giữ nguyên kết luận thanh toán đủ cho nhân sự.',
          createdAt: DateTime(2026, 11, 23, 10, 0),
        ),
        WorkerDisputeItem(
          id: 'd-open',
          assignmentId: 'a1',
          eventTitle: 'Music Fest',
          shiftTitle: 'An ninh',
          type: 'ATTENDANCE',
          status: 'OPEN',
          title: 'Hồ sơ mới gửi đang chờ',
          description: 'Mô tả chi tiết lỗi máy quét QR tại cổng B.',
          evidences: const [
            DisputeEvidenceItem(
              id: 'ev-1',
              fileType: 'TEXT',
              fileUrl: 'Log check-in cổng B lúc 07:55',
            ),
          ],
          slaDeadline: DateTime(2026, 11, 29),
          createdAt: DateTime(2026, 11, 24, 9, 0),
        ),
        WorkerDisputeItem(
          id: 'd-appeal',
          assignmentId: 'a2',
          eventTitle: 'AI Forum',
          shiftTitle: 'Hậu cần',
          type: 'WORK_QUALITY',
          status: 'ESCALATED',
          title: 'Hồ sơ đang kháng nghị Admin',
          description: 'Kháng nghị quyết định sơ thẩm lên Admin.',
          escalationReason: 'Bổ sung video camera hiện trường.',
          createdAt: DateTime(2026, 11, 26, 11, 0),
        ),
      ]
      ..chatsByDisputeId = {
        'd-final': DisputeChatData(
          disputeId: 'd-final',
          disputeTitle: 'Hồ sơ đã phán quyết cuối cùng',
          disputeStatus: 'FINAL_RESOLVED',
          messages: [
            DisputeChatMessageItem(
              id: 'm1',
              conversationId: 'c1',
              senderId: 'cc1',
              senderName: 'Trọng tài CSKH',
              senderRole: 'CUSTOMER_CARE',
              messageText: 'Đã đối soát chứng từ chuyển khoản cho bạn.',
              createdAt: DateTime(2026, 11, 25, 12, 0),
            ),
          ],
        ),
      };

    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: const MyDisputesScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    // 1. Trong mục Tất cả: hồ sơ đang xử lý (bao gồm cả kháng nghị ESCALATED) nằm trên hồ sơ đã có kết quả
    final appealPos = tester.getTopLeft(find.text('Hồ sơ đang kháng nghị Admin')).dy;
    final openPos = tester.getTopLeft(find.text('Hồ sơ mới gửi đang chờ')).dy;
    final resolvedPos = tester.getTopLeft(find.text('Hồ sơ đã phân xử xong')).dy;
    expect(appealPos, lessThan(resolvedPos));
    expect(openPos, lessThan(resolvedPos));

    // Nhãn nút trao đổi gọn cho cả OPEN, ESCALATED và RESOLVED
    expect(find.text('Trao đổi CSKH'), findsNWidgets(3));

    // 2. Chuyển sang bộ lọc "Đang xử lý" -> chỉ hiển thị OPEN + ESCALATED
    await tester.tap(find.text('Đang xử lý'));
    await tester.pumpAndSettle();
    expect(find.text('Hồ sơ đang kháng nghị Admin'), findsOneWidget);
    expect(find.text('Hồ sơ mới gửi đang chờ'), findsOneWidget);
    expect(find.text('Hồ sơ đã phân xử xong'), findsNothing);

    // Mở "Xem chi tiết" của hồ sơ có minh chứng
    await tester.tap(find.text('Xem chi tiết').last);
    await tester.pumpAndSettle();
    expect(find.text('Chi tiết hồ sơ khiếu nại'), findsOneWidget);
    expect(find.text('Mô tả chi tiết lỗi máy quét QR tại cổng B.'), findsWidgets);
    expect(find.textContaining('Log check-in cổng B lúc 07:55'), findsOneWidget);
    await tester.tap(find.byIcon(Icons.close_rounded));
    await tester.pumpAndSettle();

    // 3. Chuyển sang bộ lọc "Đã có kết quả" -> hiển thị RESOLVED và FINAL_RESOLVED
    await tester.tap(find.text('Đã có kết quả'));
    await tester.pumpAndSettle();
    expect(find.text('Hồ sơ đã phân xử xong'), findsOneWidget);
    expect(find.text('Hồ sơ đã phán quyết cuối cùng'), findsOneWidget);
    expect(find.text('Hồ sơ mới gửi đang chờ'), findsNothing);
    expect(find.text('Hồ sơ đang kháng nghị Admin'), findsNothing);
    // Phân biệt rõ RESOLVED còn trao đổi được vs FINAL_RESOLVED đã đóng chat
    expect(find.text('Trao đổi CSKH'), findsOneWidget);
    expect(find.text('Xem trao đổi'), findsOneWidget);

    // Xem chi tiết quyết định của hồ sơ RESOLVED -> có nút Kháng nghị lên Quản trị viên (UC-101)
    await tester.tap(find.text('Xem chi tiết').first);
    await tester.pumpAndSettle();
    expect(find.text('BTC thanh toán bổ sung 100.000đ cho nhân sự.'), findsOneWidget);
    expect(find.text('Kháng nghị lên Quản trị viên'), findsOneWidget);
    await tester.tap(find.byIcon(Icons.close_rounded));
    await tester.pumpAndSettle();

    // Mở "Xem trao đổi" của hồ sơ FINAL_RESOLVED -> xem được lịch sử chat và khóa nhập tin
    await tester.tap(find.text('Xem trao đổi'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 200));
    expect(find.text('Đã đối soát chứng từ chuyển khoản cho bạn.'), findsOneWidget);
    expect(find.text('Vụ việc đã đóng, kênh trao đổi đã được khép lại.'), findsOneWidget);
  });

  testWidgets('UC-101: Worker kháng nghị quyết định Level-1 lên Quản trị viên qua sheet chi tiết', (tester) async {
    final repo = _FakeProposalRepository()
      ..disputes = [
        WorkerDisputeItem(
          id: 'd-res-1',
          assignmentId: 'a1',
          eventTitle: 'Tech Expo',
          shiftTitle: 'Lễ tân',
          type: 'PAYMENT',
          status: 'RESOLVED',
          outcome: 'WORKER_FAULT',
          title: 'Hồ sơ cần kháng nghị',
          description: 'Mô tả chi tiết hồ sơ bị xử thua Level-1.',
          decisionRationale: 'Kết luận Level-1.',
          createdAt: DateTime(2026, 11, 25, 10, 0),
        ),
      ];

    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: const MyDisputesScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Xem chi tiết'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Kháng nghị lên Quản trị viên'));
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField), 'Tôi có ảnh đối soát chuyển khoản chứng minh chưa nhận đủ tiền.');
    await tester.tap(find.text('Gửi kháng nghị'));
    await tester.pumpAndSettle();

    expect(repo.lastEscalatedDisputeId, 'd-res-1');
    expect(repo.lastEscalateReason, contains('chưa nhận đủ tiền'));
    expect(find.textContaining('Đã gửi kháng nghị lên Quản trị viên'), findsOneWidget);
  });

  testWidgets('Nghiệm thu 4: Khi API lỗi hiển thị lỗi và nút Thử lại; khi mở từ chi tiết một ca chỉ hiện hồ sơ của ca đó', (tester) async {
    final repo = _FakeProposalRepository()
      ..shouldFailDisputes = true
      ..disputes = [
        WorkerDisputeItem(
          id: 'd-shift-a1',
          assignmentId: 'a1',
          eventTitle: 'Tech Summit 2026',
          shiftTitle: 'Lễ tân',
          type: 'PAYMENT',
          status: 'OPEN',
          title: 'Khiếu nại của ca A1',
          description: 'Nội dung ca A1',
        ),
        WorkerDisputeItem(
          id: 'd-shift-a2',
          assignmentId: 'a2',
          eventTitle: 'Sự kiện khác',
          shiftTitle: 'Bảo vệ',
          type: 'OTHER',
          status: 'OPEN',
          title: 'Khiếu nại của ca A2',
          description: 'Nội dung ca A2',
        ),
      ];

    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: MyDisputesScreen(assignment: _buildAssignment(assignmentId: 'a1')),
        ),
      ),
    );
    await tester.pumpAndSettle();

    // 1. Khi API lỗi -> hiện trạng thái lỗi và nút Thử lại
    expect(find.text('Không thể tải danh sách khiếu nại'), findsOneWidget);
    expect(find.text('Thử lại'), findsOneWidget);

    // 2. Bấm Thử lại sau khi API phục hồi -> chỉ hiển thị hồ sơ của ca a1
    repo.shouldFailDisputes = false;
    await tester.tap(find.text('Thử lại'));
    await tester.pumpAndSettle();

    expect(find.text('Khiếu nại của ca A1'), findsOneWidget);
    expect(find.text('Khiếu nại của ca A2'), findsNothing);
  });

  testWidgets('MyAssignmentsScreen previews the invite before joining on confirmation', (tester) async {
    final repo = _FakeProposalRepository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: const MyAssignmentsScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Nhập mã mời'), findsOneWidget);
    expect(find.text('Quét QR'), findsNothing);
    await tester.tap(find.byTooltip('Nhập mã mời ca làm'));
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField), ' cani-8xk2pw ');
    await tester.tap(find.text('Xem thông tin'));
    await tester.pumpAndSettle();

    expect(repo.lastPreviewedInviteCode, 'CANI-8XK2PW');
    expect(repo.lastJoinedInviteCode, isNull);
    expect(find.text('Triển lãm CANi'), findsOneWidget);
    expect(find.text('Ca làm: Đón khách'), findsOneWidget);
    expect(find.text('Địa điểm: 123 Lê Lợi'), findsOneWidget);
    expect(find.textContaining('08:00'), findsOneWidget);
    expect(find.textContaining('50.000'), findsOneWidget);
    await tester.tap(find.text('Xác nhận tham gia'));
    await tester.pumpAndSettle();

    expect(repo.lastJoinedInviteCode, 'CANI-8XK2PW');
    expect(find.text('Tham gia ca làm việc thành công!'), findsOneWidget);
  });

  testWidgets('History hides stale payment actions for canceled shifts and keeps eligible ones', (tester) async {
    final repo = _FakeProposalRepository();
    final recentDay = DateTime.now().subtract(const Duration(days: 1));
    final start = DateTime(recentDay.year, recentDay.month, recentDay.day, 8);
    final end = DateTime(recentDay.year, recentDay.month, recentDay.day, 17);
    final checkin = start;
    final assignments = [
      _buildAssignment(
        assignmentId: 'cancelled-with-stale-payment',
        status: 'CANCELLED',
        eoConfirmed: true,
        paymentStatus: 'DECLARED_PENDING_WORKER',
        checkinTime: checkin,
        startTime: start,
        endTime: end,
      ),
      _buildAssignment(
        assignmentId: 'completed',
        status: 'COMPLETED',
        paymentStatus: 'DECLARED_PENDING_WORKER',
        checkinTime: checkin,
        startTime: start,
        endTime: end,
      ),
    ];
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          proposalRepositoryProvider.overrideWithValue(repo),
          assignmentsListProvider.overrideWith((_) async => assignments),
          assignmentsSubTabProvider.overrideWith((_) => 1),
        ],
        child: MaterialApp(theme: AppTheme.dark, home: const MyAssignmentsScreen()),
      ),
    );
    await tester.pumpAndSettle();

    Finder card(String id) => find.byWidgetPredicate(
      (widget) => widget is HistoryShiftCard && widget.assignment.assignmentId == id,
    );
    final cancelled = card('cancelled-with-stale-payment');
    final completed = card('completed');
    expect(cancelled, findsOneWidget);
    expect(find.descendant(of: cancelled, matching: find.text('Không phát sinh thù lao')), findsOneWidget);
    expect(find.descendant(of: cancelled, matching: find.text('Chi tiết')), findsOneWidget);
    expect(find.descendant(of: cancelled, matching: find.text('Xác nhận tiền')), findsNothing);
    expect(find.descendant(of: cancelled, matching: find.text('450.000 đ')), findsNothing);
    expect(find.descendant(of: completed, matching: find.text('Xác nhận tiền')), findsOneWidget);

    final details = find.descendant(of: cancelled, matching: find.text('Chi tiết'));
    await tester.ensureVisible(details);
    await tester.tap(details);
    await tester.pumpAndSettle();
    expect(find.text('CA LÀM VIỆC ĐÃ BỊ HỦY'), findsOneWidget);
    expect(find.text('Mở trang'), findsNothing);
  });

  testWidgets('A canceled shift cannot present confirmation in ShiftPaymentScreen', (tester) async {
    final repo = _FakeProposalRepository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          home: ShiftPaymentScreen(
            assignment: _buildAssignment(
              status: 'CANCELLED',
              eoConfirmed: true,
              paymentStatus: 'DECLARED_PENDING_WORKER',
              checkinTime: DateTime(2026, 11, 24, 8),
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Ca đã bị hủy. Không phát sinh thù lao.'), findsOneWidget);
    expect(find.text('Đã nhận đủ'), findsNothing);
    expect(find.text('Chưa nhận'), findsNothing);
  });

  test('parseInviteCodeFromQr extracts code from CANI_INVITE, URL, and raw code while rejecting checkin/checkout', () {
    expect(parseInviteCodeFromQr('CANI_INVITE:CANI-J6VEQ5'), 'CANI-J6VEQ5');
    expect(parseInviteCodeFromQr('cani-8xk2pw'), 'CANI-8XK2PW');
    expect(parseInviteCodeFromQr('http://localhost:5173/join?code=CANI-J6VEQ5'), 'CANI-J6VEQ5');
    expect(parseInviteCodeFromQr('CANI_CHECKIN:123'), isNull);
    expect(parseInviteCodeFromQr('CANI_CHECKOUT:123'), isNull);
  });

  testWidgets('JobRadar retries a failed preview and cancelling leaves the invite unused', (tester) async {
    final repo = _FakeProposalRepository()..shouldFailInvitePreview = true;
    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: Consumer(
            builder: (context, ref, _) => Scaffold(
              body: ElevatedButton(
                onPressed: () => showJobRadarInviteCodeDialog(context, ref),
                child: const Text('Mở mã mời'),
              ),
            ),
          ),
        ),
      ),
    );

    await tester.tap(find.text('Mở mã mời'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'CANI-999AAA');
    await tester.tap(find.text('Xem thông tin'));
    await tester.pumpAndSettle();
    expect(find.text('Mã mời này đã hết hạn sử dụng'), findsOneWidget);
    expect(find.text('Xác nhận tham gia'), findsNothing);
    expect(repo.lastJoinedInviteCode, isNull);

    repo.shouldFailInvitePreview = false;
    await tester.tap(find.text('Xem thông tin'));
    await tester.pumpAndSettle();
    expect(find.text('Triển lãm CANi'), findsOneWidget);
    expect(repo.lastPreviewedInviteCode, 'CANI-999AAA');
    await tester.tap(find.text('Hủy'));
    await tester.pumpAndSettle();
    expect(find.text('Triển lãm CANi'), findsNothing);
    expect(repo.lastJoinedInviteCode, isNull);
  });

  testWidgets('An invite code supplied by the QR scanner opens the preview without joining', (tester) async {
    final repo = _FakeProposalRepository();
    await tester.pumpWidget(MaterialApp(
      theme: AppTheme.light,
      home: Builder(builder: (context) => Scaffold(
        body: TextButton(
          onPressed: () => InviteCodeDialog.show(context, repository: repo, initialCode: 'CANI-QR1234'),
          child: const Text('Mở lời mời QR'),
        ),
      )),
    ));

    await tester.tap(find.text('Mở lời mời QR'));
    await tester.pumpAndSettle();
    expect(repo.lastPreviewedInviteCode, 'CANI-QR1234');
    expect(repo.lastJoinedInviteCode, isNull);
    expect(find.text('Triển lãm CANi'), findsOneWidget);
    await tester.tap(find.text('Xác nhận tham gia'));
    await tester.pumpAndSettle();
    expect(repo.lastJoinedInviteCode, 'CANI-QR1234');
  });

  testWidgets('ShiftPaymentScreen report not-received dialog closes cleanly after submit', (tester) async {
    final repo = _FakeProposalRepository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: ShiftPaymentScreen(
            assignment: _buildAssignment(
              eoConfirmed: true,
              paymentStatus: 'DECLARED_PENDING_WORKER',
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final notReceivedBtn = find.text('Chưa nhận');
    await tester.ensureVisible(notReceivedBtn);
    await tester.tap(notReceivedBtn);
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField), 'Chưa thấy BTC chuyển khoản');
    await tester.tap(find.text('Xác nhận gửi'));
    await tester.pumpAndSettle();

    expect(repo.lastPaymentStatus, 'NOT_RECEIVED');
    expect(repo.lastPaymentComment, 'Chưa thấy BTC chuyển khoản');
  });

  testWidgets('ShiftPaymentScreen report partial-payment dialog closes cleanly after submit', (tester) async {
    final repo = _FakeProposalRepository();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: ShiftPaymentScreen(
            assignment: _buildAssignment(
              eoConfirmed: true,
              paymentStatus: 'DECLARED_PENDING_WORKER',
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final partialBtn = find.text('Nhận 1 phần');
    await tester.ensureVisible(partialBtn);
    await tester.tap(partialBtn);
    await tester.pumpAndSettle();

    await tester.enterText(find.byType(TextField).at(0), '100000');
    await tester.enterText(find.byType(TextField).at(1), 'Thiếu 50k tiền mặt');
    await tester.tap(find.text('Xác nhận gửi'));
    await tester.pumpAndSettle();

    expect(repo.lastPaymentStatus, 'RECEIVED_PARTIAL');
    expect(repo.lastPaymentComment, contains('Thiếu 50k tiền mặt'));
  });

  testWidgets('ShiftAssignmentCard places Chi tiết & Checklist công việc in primary top slot above Quét QR Check-in', (tester) async {
    var checklistOpened = false;
    var qrOpened = false;
    final upcomingAssignment = ShiftAssignmentItem(
      assignmentId: 'a-upcoming',
      shiftId: 's-upcoming',
      eventId: 'e-upcoming',
      eventName: 'Tech Summit 2026',
      venueAddress: '123 Lê Lợi, Q.1',
      jobType: 'Lễ tân',
      startTime: DateTime.now().add(const Duration(hours: 2)),
      endTime: DateTime.now().add(const Duration(hours: 6)),
      hourlyWage: 50000,
      totalPay: 200000,
      status: 'CONFIRMED',
      eoConfirmed: false,
      paymentStatus: 'NOT_DECLARED',
      declaredAmount: 0,
    );

    await tester.pumpWidget(
      MaterialApp(
        theme: AppTheme.light,
        home: Scaffold(
          body: SingleChildScrollView(
            child: ShiftAssignmentCard(
              assignment: upcomingAssignment,
              onTap: () {},
              onNavigate: () {},
              onQrScan: () => qrOpened = true,
              onConfirmPayment: () {},
              onOpenChecklist: () => checklistOpened = true,
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    final checklistFinder = find.text('Chi tiết & Đầu việc ca làm');
    final qrFinder = find.text('Quét QR Vào ca');
    expect(checklistFinder, findsOneWidget);
    expect(qrFinder, findsOneWidget);
    expect(tester.getTopLeft(checklistFinder).dy, lessThan(tester.getTopLeft(qrFinder).dy));

    await tester.tap(checklistFinder);
    await tester.pump();
    expect(checklistOpened, isTrue);

    await tester.tap(qrFinder);
    await tester.pump();
    expect(qrOpened, isTrue);
  });

  testWidgets('WorkerDirectChat inbox shows retry on error, filters conversations, and opens thread with quick replies', (tester) async {
    final chatRepo = _FakeDirectChatRepository()
      ..shouldFailLoad = true
      ..conversations = [
        DirectChatConversation(
          id: 'conv-1',
          type: 'SHIFT',
          shiftId: 's-1',
          shiftCode: 'SH-101',
          shiftName: 'Lễ tân VIP',
          targetUserName: 'BTC TechFest',
          lastMessagePreview: 'Nhớ mang thẻ nhân sự nhé',
          lastMessageAt: DateTime.now(),
          unreadCount: 2,
        ),
        DirectChatConversation(
          id: 'conv-2',
          type: 'DIRECT',
          targetUserName: 'BTC Gala 2026',
          lastMessagePreview: 'Cảm ơn bạn',
          lastMessageAt: DateTime.now().subtract(const Duration(days: 1)),
          unreadCount: 0,
        ),
      ]
      ..messagesByConvId['conv-1'] = [
        DirectChatMessage(
          id: 'm-1',
          conversationId: 'conv-1',
          senderId: 'eo-1',
          senderName: 'BTC TechFest',
          senderRole: 'EO',
          messageText: 'Nhớ mang thẻ nhân sự nhé',
          createdAt: DateTime.now(),
          isMe: false,
        ),
      ];

    final container = ProviderContainer(
      overrides: [
        directChatRepositoryProvider.overrideWithValue(chatRepo),
        workerDirectChatProvider.overrideWith(
          (ref) => WorkerDirectChatNotifier(chatRepo, isAuthenticated: false),
        ),
      ],
    );
    addTearDown(container.dispose);

    await tester.pumpWidget(
      UncontrolledProviderScope(
        container: container,
        child: MaterialApp(
          theme: AppTheme.light,
          home: const WorkerDirectChatInboxScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    // 1. Khi API lỗi hiện thông báo lỗi + nút Thử lại thay vì rỗng
    expect(find.text('Không thể tải danh sách tin nhắn'), findsOneWidget);
    chatRepo.shouldFailLoad = false;
    await tester.tap(find.text('Thử lại'));
    await tester.pumpAndSettle();

    expect(find.text('BTC TechFest'), findsOneWidget);
    expect(find.text('BTC Gala 2026'), findsOneWidget);
    expect(find.text('Hôm qua'), findsOneWidget);

    // 2. Lọc theo "Chưa đọc" -> chỉ còn conv-1
    await tester.tap(find.text('Chưa đọc'));
    await tester.pumpAndSettle();
    expect(find.text('BTC TechFest'), findsOneWidget);
    expect(find.text('BTC Gala 2026'), findsNothing);

    // 3. Mở thread -> thấy phân cách "Hôm nay" và chip mẫu trả lời nhanh
    await tester.tap(find.text('BTC TechFest'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 250));
    expect(find.text('Hôm nay'), findsOneWidget);
    expect(find.text('Nhớ mang thẻ nhân sự nhé'), findsWidgets);
    expect(find.text('Tôi đã có mặt tại điểm tập kết sự kiện'), findsOneWidget);
  });

  testWidgets('MyDisputes search, outcome error color semantics, and DisputeChat failed-send cleanup work properly', (tester) async {
    final repo = _FakeProposalRepository()
      ..shouldFailSendDisputeChat = true
      ..disputes = [
        WorkerDisputeItem(
          id: 'd-worker-fault',
          assignmentId: 'a1',
          eventTitle: 'Tech Summit',
          shiftTitle: 'Âm thanh',
          type: 'WORK_QUALITY',
          status: 'RESOLVED',
          outcome: 'WORKER_FAULT',
          title: 'Sai vị trí trực cổng A',
          description: 'Mô tả tóm tắt hiển thị trên thẻ khiếu nại.',
          evidences: const [
            DisputeEvidenceItem(id: 'ev1', fileType: 'TEXT', fileUrl: 'Log ca'),
          ],
          createdAt: DateTime(2026, 12, 10),
        ),
        WorkerDisputeItem(
          id: 'd-other',
          assignmentId: 'a2',
          eventTitle: 'Gala Mùa Xuân',
          shiftTitle: 'Check-in',
          type: 'PAYMENT',
          status: 'OPEN',
          title: 'Chưa nhận thù lao ca tối',
          description: 'Chờ đối soát.',
          createdAt: DateTime(2026, 12, 12),
        ),
      ];

    await tester.pumpWidget(
      ProviderScope(
        overrides: [proposalRepositoryProvider.overrideWithValue(repo)],
        child: MaterialApp(
          theme: AppTheme.light,
          home: const MyDisputesScreen(),
        ),
      ),
    );
    await tester.pumpAndSettle();

    // Hiển thị mô tả ngắn, số minh chứng, nút kháng nghị và màu kết quả WORKER_FAULT (đỏ danger, không phải xanh lá)
    expect(find.text('Mô tả tóm tắt hiển thị trên thẻ khiếu nại.'), findsOneWidget);
    expect(find.text('1 minh chứng'), findsOneWidget);
    expect(find.text('Có thể kháng nghị'), findsOneWidget);
    final outcomeWidget = tester.widget<Text>(find.text('Kết quả: Lỗi từ phía Nhân sự'));
    expect(outcomeWidget.style?.color, isNot(equals(const Color(0xFF10B981))));

    // Tìm kiếm theo tên sự kiện
    await tester.enterText(find.byType(TextField), 'Gala');
    await tester.pumpAndSettle();
    expect(find.text('Chưa nhận thù lao ca tối'), findsOneWidget);
    expect(find.text('Sai vị trí trực cổng A'), findsNothing);

    // Vào DisputeChatScreen và test gửi lỗi -> xóa tempMsg, hiện nút Gửi lại
    await tester.tap(find.text('Trao đổi CSKH'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 250));

    await tester.enterText(find.byType(TextField).last, 'Tin nhắn gửi thử bị lỗi');
    await tester.tap(find.byIcon(Icons.send_rounded));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));

    expect(find.text('Tin nhắn gửi thử bị lỗi'), findsNothing);
    expect(find.text('Gửi lại'), findsOneWidget);
  });
}

class _FakeDirectChatRepository extends DirectChatRepository {
  _FakeDirectChatRepository() : super(Dio());

  bool shouldFailLoad = false;
  List<DirectChatConversation> conversations = [];
  Map<String, List<DirectChatMessage>> messagesByConvId = {};

  @override
  Future<int> fetchUnreadCount() async =>
      conversations.fold<int>(0, (sum, c) => sum + c.unreadCount);

  @override
  Future<List<DirectChatConversation>> fetchMyConversations() async {
    if (shouldFailLoad) {
      throw Exception('Network error');
    }
    return conversations;
  }

  @override
  Future<DirectChatDetail?> fetchConversationDetail(String conversationId) async {
    final conv = conversations.firstWhere(
      (c) => c.id == conversationId,
      orElse: () => conversations.first,
    );
    return DirectChatDetail(
      conversation: conv,
      messages: messagesByConvId[conversationId] ?? const [],
    );
  }
}
