import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:geolocator/geolocator.dart';

import 'package:cani/app/theme.dart';
import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/models/user_dto.dart';
import 'package:cani/features/auth/providers/auth_provider.dart';
import 'package:cani/features/direct_chat/data/direct_chat_repository.dart';
import 'package:cani/features/direct_chat/providers/worker_direct_chat_provider.dart';
import 'package:cani/features/ekyc/data/ekyc_repository.dart';
import 'package:cani/features/ekyc/models/ekyc_models.dart';
import 'package:cani/features/ekyc/providers/ekyc_provider.dart';
import 'package:cani/features/job_proposals/data/proposal_repository.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_radar/data/job_radar_repository.dart';
import 'package:cani/features/job_radar/models/job_radar_models.dart';
import 'package:cani/features/job_radar/providers/job_radar_provider.dart';
import 'package:cani/features/job_radar/screens/job_radar_screen.dart';
import 'package:cani/features/job_radar/widgets/job_radar_filter_bar.dart';
import 'package:cani/features/job_radar/widgets/job_radar_proposal_detail_sheet.dart';
import 'package:cani/features/job_radar/widgets/job_radar_proposal_presenter.dart';
import 'package:cani/features/skill_verification/data/skill_verification_repository.dart';
import 'package:cani/features/skill_verification/models/skill_models.dart';
import 'package:cani/features/skill_verification/providers/skill_verification_provider.dart';

class _FakeGeolocatorPlatform extends GeolocatorPlatform {
  @override
  Future<bool> isLocationServiceEnabled() async => true;

  @override
  Future<LocationPermission> checkPermission() async => LocationPermission.whileInUse;

  @override
  Future<LocationPermission> requestPermission() async => LocationPermission.whileInUse;

  @override
  Future<Position> getCurrentPosition({LocationSettings? locationSettings}) async => Position(
        longitude: 106.7009,
        latitude: 10.7769,
        timestamp: DateTime(2026, 1, 1),
        accuracy: 10,
        altitude: 0,
        altitudeAccuracy: 0,
        heading: 0,
        headingAccuracy: 0,
        speed: 0,
        speedAccuracy: 0,
      );
}

class _FakeAuthRepository implements AuthRepository {
  @override
  Future<String> uploadWorkerAvatar(List<int> bytes, String fileName) async =>
      'https://images.example.test/$fileName';

  @override
  Future<void> removeWorkerAvatar() async {}

  @override
  Future<UserDto?> getSavedUser() async => const UserDto(
        id: 'user-1',
        email: 'worker@cani.vn',
        fullName: 'Trần Minh Khang',
        role: 'WORKER',
        status: 'ACTIVE',
      );

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _FakeEkycRepository implements EkycRepository {
  @override
  Future<EkycConsentPolicy> getConsentPolicy({String? token}) async => EkycConsentPolicy.fallback;

  @override
  Future<EkycVerificationItem?> getMyEkycStatus({String? token}) async => EkycVerificationItem(
        verificationId: 'ekyc-1',
        workerId: 'w-1',
        workerName: 'Trần Minh Khang',
        cccdNumberMasked: '********1234',
        fullName: 'Trần Minh Khang',
        routingDecision: 'AUTO_APPROVED',
        routingReason: 'OK',
        status: 'APPROVED',
        createdAt: DateTime(2026, 1, 1),
      );

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _FakeDirectChatRepository implements DirectChatRepository {
  @override
  Future<int> fetchUnreadCount() async => 0;

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _FakeSkillVerificationRepository implements SkillVerificationRepository {
  @override
  Future<List<SkillModel>> getTaxonomy() async => const [];

  @override
  Future<List<WorkerSkillPointModel>> getSkillPoints() async => const [
        WorkerSkillPointModel(
          id: 'sp-1',
          jobType: 'BARTENDER',
          spVerify: 50,
          spExperience: 150,
          spRating: 100,
          totalSp: 300,
          tier: 'GOLD',
          totalShiftsCompleted: 8,
          avgRating: 4.9,
        ),
      ];

  @override
  Future<List<SkillVerificationResult>> getHistory() async => const [];

  @override
  Future<List<WorkerSkillItem>> getMySkills() async => const [];

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _FakeProposalRepository implements ProposalRepository {
  List<JobProposalItem> proposals = const [];
  bool throwOnFetch = false;
  bool acceptCalled = false;
  bool rejectCalled = false;

  @override
  Future<WorkerPreferencesModel> fetchPreferences({String? token}) async => const WorkerPreferencesModel(
        baseAddress: 'Quận 1, TP.HCM',
        baseLat: 10.7769,
        baseLng: 106.7009,
        maxDistanceKm: 15,
        isOnline: true,
      );

  @override
  Future<List<JobProposalItem>> fetchProposals({String? token}) async {
    if (throwOnFetch) throw const RepositoryException('Network error');
    return proposals;
  }

  @override
  Future<bool> acceptProposal(String proposalId, {String? token}) async {
    acceptCalled = true;
    proposals = proposals.where((p) => p.proposalId != proposalId).toList();
    return true;
  }

  @override
  Future<bool> rejectProposal(String proposalId, String reason, {String? token}) async {
    rejectCalled = true;
    proposals = proposals.where((p) => p.proposalId != proposalId).toList();
    return true;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _FakeJobRadarRepository implements JobRadarRepository {
  List<NearbyShiftItem> shifts = const [];
  bool throwOnScan = false;
  bool onlineStatus = true;
  final List<String> appliedShiftIds = [];

  @override
  Future<List<NearbyShiftItem>> getNearbyShifts({
    double lat = 10.7769,
    double lng = 106.7009,
    double radiusKm = 15.0,
  }) async {
    if (throwOnScan) throw Exception('Radar offline');
    return shifts;
  }

  @override
  Future<bool> setOnlineStatus({required bool isOnline, double? lat, double? lng}) async {
    onlineStatus = isOnline;
    return isOnline;
  }

  @override
  Future<void> applyForShift(String shiftId) async {
    appliedShiftIds.add(shiftId);
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

JobProposalItem _makeProposal(
  String id, {
  String eventName = 'Gala Công Nghệ',
  String jobType = 'Lễ tân VIP',
  DateTime? expiresAt,
  String? imageUrl,
  String status = 'PENDING',
}) {
  final now = DateTime.now();
  return JobProposalItem(
    proposalId: id,
    shiftId: 'shift-prop-$id',
    eventId: 'evt-$id',
    eventName: eventName,
    venueAddress: '123 Lê Lợi, Q.1',
    jobType: jobType,
    description: 'Đón tiếp khách mời',
    startTime: now.add(const Duration(hours: 3)),
    endTime: now.add(const Duration(hours: 7)),
    expiresAt: expiresAt ?? now.add(const Duration(minutes: 25)),
    hourlyWage: 80000,
    allowance: 20000,
    totalEstimatedPay: 340000,
    matchScore: 95,
    status: status,
    imageUrl: imageUrl,
  );
}

NearbyShiftItem _makeShift(
  String id, {
  String eventName = 'Sự Kiện Âm Nhạc',
  String jobType = 'Điều phối viên',
  bool emergency = true,
  bool conflicting = false,
}) {
  final now = DateTime.now();
  return NearbyShiftItem(
    shiftId: id,
    eventId: 'evt-$id',
    eventName: eventName,
    jobType: jobType,
    locationAddress: 'Quận 7, TP.HCM',
    locationLat: 10.732,
    locationLng: 106.721,
    hourlyWage: 70000,
    allowance: 0,
    startTime: now.add(const Duration(hours: 4)),
    endTime: now.add(const Duration(hours: 8)),
    distanceKm: 2.3,
    requiredWorkers: 5,
    confirmedWorkers: 2,
    remainingWorkers: 3,
    emergency: emergency,
    isConflicting: conflicting,
  );
}

Future<ProviderContainer> _pumpRadarScreen(
  WidgetTester tester, {
  required _FakeProposalRepository proposalRepo,
  required _FakeJobRadarRepository radarRepo,
  Size viewport = const Size(412, 840),
  double textScale = 1.0,
  ThemeMode themeMode = ThemeMode.light,
  bool showIncomingProposals = false,
}) async {
  tester.view.physicalSize = viewport;
  tester.view.devicePixelRatio = 1.0;

  final container = ProviderContainer(
    overrides: [
      authRepositoryProvider.overrideWith((ref) => _FakeAuthRepository()),
      ekycRepositoryProvider.overrideWith((ref) => _FakeEkycRepository()),
      skillVerificationRepositoryProvider.overrideWith((ref) => _FakeSkillVerificationRepository()),
      proposalRepositoryProvider.overrideWith((ref) => proposalRepo),
      jobRadarRepositoryProvider.overrideWith((ref) => radarRepo),
      workerDirectChatProvider.overrideWith(
        (ref) => WorkerDirectChatNotifier(_FakeDirectChatRepository(), isAuthenticated: false),
      ),
    ],
  );

  // Trigger auth & ekyc check cleanly
  await container.read(authStateProvider.notifier).checkAuthStatus();
  await container.read(ekycProvider.notifier).checkStatus();
  await container.read(skillVerificationProvider.notifier).loadAll();

  await tester.pumpWidget(
    UncontrolledProviderScope(
      container: container,
      child: MaterialApp(
        theme: AppTheme.light,
        darkTheme: AppTheme.dark,
        themeMode: themeMode,
        builder: (ctx, child) => MediaQuery(
          data: MediaQuery.of(ctx).copyWith(textScaler: TextScaler.linear(textScale)),
          child: child!,
        ),
        home: showIncomingProposals
            ? const Stack(
                fit: StackFit.expand,
                children: [JobRadarScreen(), JobRadarProposalPresenter()],
              )
            : const JobRadarScreen(),
      ),
    ),
  );

  for (var i = 0; i < 6; i++) {
    await tester.pump(const Duration(milliseconds: 40));
  }
  return container;
}

void main() {
  setUpAll(() {
    GeolocatorPlatform.instance = _FakeGeolocatorPlatform();
  });

  setUp(() {
    FlutterSecureStorage.setMockInitialValues({});
  });

  tearDown(() {
    TestWidgetsFlutterBinding.ensureInitialized().platformDispatcher.views.first.resetPhysicalSize();
    TestWidgetsFlutterBinding.ensureInitialized().platformDispatcher.views.first.resetDevicePixelRatio();
  });

  testWidgets('Empty state shows compact header, filter row, and single Đang tìm ca quanh bạn line', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final radarRepo = _FakeJobRadarRepository();

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    // Compact header shows Worker name (without long greeting) and Nhận việc toggle
    expect(find.text('Trần Minh Khang'), findsOneWidget);
    expect(find.textContaining('Chào buổi'), findsNothing);
    expect(find.text('Nhận việc'), findsOneWidget);
    expect(find.textContaining('Hạng'), findsNothing);
    expect(find.textContaining('SP'), findsNothing);

    // Filter toolbar chips present cleanly
    expect(find.text('Mã mời'), findsOneWidget);
    expect(find.text('DS (0)'), findsOneWidget);

    // Empty state single line on map
    expect(find.text('Đang tìm ca quanh bạn'), findsOneWidget);
    expect(find.text('Lời mời làm việc'), findsNothing);
    expect(find.text('Ca gần bạn'), findsNothing);
  });

  testWidgets('Header receives the new avatar immediately and falls back after removal', (tester) async {
    final container = await _pumpRadarScreen(
      tester,
      proposalRepo: _FakeProposalRepository(),
      radarRepo: _FakeJobRadarRepository(),
    );
    addTearDown(container.dispose);
    final auth = container.read(authStateProvider.notifier);
    final header = find.byType(JobRadarCompactHeader);
    final images = find.descendant(of: header, matching: find.byType(Image));
    expect(images, findsNothing);

    await auth.uploadAvatar([1, 2, 3], 'avatar.jpg');
    await tester.pump();
    final avatar = tester.widget<Image>(images).image as NetworkImage;
    expect(avatar.url, 'https://images.example.test/avatar.jpg');

    await auth.uploadAvatar([1, 2, 3], 'replacement.jpg');
    await tester.pump();
    final replacement = tester.widget<Image>(images).image as NetworkImage;
    expect(replacement.url, 'https://images.example.test/replacement.jpg');

    await auth.removeAvatar();
    await tester.pump();
    expect(images, findsNothing);
    expect(find.descendant(of: header, matching: find.text('T')), findsOneWidget);
  });

  testWidgets('Nearby shifts only -> shows single Ca gần bạn card with Xem chi tiết and Nhận ca', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final radarRepo = _FakeJobRadarRepository()..shifts = [_makeShift('s1', emergency: true)];

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    expect(find.text('Đang tìm ca quanh bạn'), findsNothing);
    expect(find.text('Ca gần bạn'), findsOneWidget);
    expect(find.text('Sự Kiện Âm Nhạc'), findsOneWidget);
    expect(find.text('Xem chi tiết'), findsOneWidget);
    expect(find.text('Nhận ca'), findsOneWidget);
    expect(find.text('DS (1)'), findsOneWidget);
  });

  testWidgets('New proposal opens the full sheet once per refresh and shows the cover', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final container = await _pumpRadarScreen(
      tester,
      proposalRepo: proposalRepo,
      radarRepo: _FakeJobRadarRepository(),
      viewport: const Size(360, 640),
      themeMode: ThemeMode.dark,
      showIncomingProposals: true,
    );
    addTearDown(container.dispose);
    final sheet = find.byType(JobProposalDetailBottomSheet);
    expect(sheet, findsNothing);

    Future<void> pumpSheetTransition() async {
      for (var i = 0; i < 8; i++) {
        await tester.pump(const Duration(milliseconds: 50));
      }
    }

    proposalRepo.proposals = [
      _makeProposal('p-new', imageUrl: '/api/v1/eo/events/images/gala.jpg'),
      _makeProposal('p-other', eventName: 'Hội Nghị AI'),
    ];
    container.invalidate(proposalsListProvider);
    await pumpSheetTransition();

    expect(sheet, findsOneWidget);
    expect(find.descendant(of: sheet, matching: find.text('Đón tiếp khách mời')), findsOneWidget);
    expect(find.descendant(of: sheet, matching: find.text('Tổng ước tính 340.000 đ')), findsOneWidget);
    expect(find.descendant(of: sheet, matching: find.text('Nhận ca')).hitTestable(), findsOneWidget);
    expect(find.descendant(of: sheet, matching: find.text('Từ chối')).hitTestable(), findsOneWidget);
    final cover = tester.widget<Image>(find.descendant(of: sheet, matching: find.byType(Image)));
    expect((cover.image as NetworkImage).url, endsWith('/api/v1/eo/events/images/gala.jpg'));
    expect(tester.takeException(), isNull);

    Navigator.of(tester.element(sheet)).pop();
    await pumpSheetTransition();
    container.invalidate(proposalsListProvider);
    await pumpSheetTransition();
    expect(sheet, findsNothing);

    proposalRepo.proposals = [
      _makeProposal('p-later', eventName: 'Lời mời mới'),
      ...proposalRepo.proposals,
    ];
    container.invalidate(proposalsListProvider);
    await pumpSheetTransition();
    expect(find.descendant(of: sheet, matching: find.text('Lời mời mới')), findsOneWidget);
  });

  testWidgets('Carousel steps through proposals and emergency shifts (1/3), Xem chi tiết opens Từ chối', (tester) async {
    final proposalRepo = _FakeProposalRepository()
      ..proposals = [
        _makeProposal('p1', eventName: 'Gala Công Nghệ'),
        _makeProposal('p2', eventName: 'Hội Nghị AI'),
      ];
    final radarRepo = _FakeJobRadarRepository()
      ..shifts = [
        _makeShift('s-em', eventName: 'Ca Khẩn Cấp', emergency: true),
      ];

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    // Carousel starts on item 1/3 with Xem chi tiết + Nhận ca (no Từ chối outside)
    expect(find.text('Lời mời làm việc'), findsOneWidget);
    expect(find.text('Gala Công Nghệ'), findsOneWidget);
    expect(find.text('1/3'), findsOneWidget);
    expect(find.text('Xem chi tiết'), findsOneWidget);
    expect(find.text('Nhận ca'), findsOneWidget);
    expect(find.text('Từ chối'), findsNothing);

    // Step next -> item 2/3, then step next -> item 3/3 (emergency nearby shift)
    await tester.tap(find.byIcon(Icons.chevron_right_rounded).last);
    await tester.pump();
    expect(find.text('2/3'), findsOneWidget);
    expect(find.text('Hội Nghị AI'), findsOneWidget);

    await tester.tap(find.byIcon(Icons.chevron_right_rounded).last);
    await tester.pump();
    expect(find.text('3/3'), findsOneWidget);
    expect(find.text('Ca Khẩn Cấp'), findsOneWidget);

    // Step back to item 1/3 and open Xem chi tiết -> Từ chối lives inside detail sheet
    await tester.tap(find.byIcon(Icons.chevron_left_rounded).last);
    await tester.pump();
    await tester.tap(find.byIcon(Icons.chevron_left_rounded).last);
    await tester.pump();
    expect(find.text('1/3'), findsOneWidget);

    await tester.tap(find.text('Xem chi tiết'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }

    expect(find.text('Từ chối'), findsOneWidget);
    await tester.tap(find.text('Từ chối'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }

    expect(proposalRepo.rejectCalled, isTrue);
    expect(find.text('Hội Nghị AI'), findsOneWidget);

    // Tapping map marker still focuses that shift while keeping invites link accessible
    container.read(jobRadarProvider.notifier).selectShift(radarRepo.shifts.first);
    await tester.pump();
    expect(find.text('Ca gần bạn'), findsOneWidget);
    expect(find.text('Lời mời (1)'), findsOneWidget);
  });

  testWidgets('API error shows failure state with Thử lại button and recovers cleanly', (tester) async {
    final proposalRepo = _FakeProposalRepository()..throwOnFetch = true;
    final radarRepo = _FakeJobRadarRepository()..throwOnScan = true;

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    expect(find.text('Thử lại'), findsOneWidget);
    expect(find.text('Đang tìm ca quanh bạn'), findsNothing);

    // Retry when API recovers
    proposalRepo.throwOnFetch = false;
    radarRepo.throwOnScan = false;
    proposalRepo.proposals = [_makeProposal('p-recovered', eventName: 'Hội Chợ Xuân')];
    await tester.tap(find.text('Thử lại'));
    for (var i = 0; i < 4; i++) {
      await tester.pump(const Duration(milliseconds: 40));
    }

    expect(find.text('Lời mời làm việc'), findsOneWidget);
    expect(find.text('Hội Chợ Xuân'), findsOneWidget);
  });

  testWidgets('Expired proposal filtered out cleanly and small screen + large text + dark mode renders without overflow', (tester) async {
    final proposalRepo = _FakeProposalRepository()
      ..proposals = [
        _makeProposal(
          'p-expired',
          eventName: 'Đã Hết Hạn',
          expiresAt: DateTime.now().subtract(const Duration(minutes: 2)),
        ),
        _makeProposal('p-live', eventName: 'Sự Kiện Còn Hạn'),
      ];
    final radarRepo = _FakeJobRadarRepository()..shifts = [_makeShift('s1')];

    final container = await _pumpRadarScreen(
      tester,
      proposalRepo: proposalRepo,
      radarRepo: radarRepo,
      viewport: const Size(360, 640),
      textScale: 1.4,
      themeMode: ThemeMode.dark,
    );
    addTearDown(container.dispose);

    expect(find.text('Đã Hết Hạn'), findsNothing);
    expect(find.text('Sự Kiện Còn Hạn'), findsOneWidget);
    // Zoom and GPS recenter controls remain visible and tappable above bottom card
    expect(find.byIcon(Icons.my_location_rounded), findsWidgets);
    expect(find.byIcon(Icons.add_rounded), findsOneWidget);
    expect(find.byIcon(Icons.remove_rounded), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('Toggle Nhận việc off hides nearby shifts, pending proposals, and job popups across map and list views', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final radarRepo = _FakeJobRadarRepository()..shifts = [_makeShift('s1', eventName: 'Ca Mở Radar')];

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    // Initially online with nearby shift card
    expect(find.text('Đang bật'), findsOneWidget);
    expect(find.text('Ca gần bạn'), findsOneWidget);

    // Tap Nhận việc switch -> Tạm tắt & clears nearby shifts from map
    await tester.tap(find.text('Nhận việc'));
    for (var i = 0; i < 4; i++) {
      await tester.pump(const Duration(milliseconds: 40));
    }
    expect(radarRepo.onlineStatus, isFalse);
    expect(find.text('Tạm tắt'), findsOneWidget);
    expect(find.text('Ca gần bạn'), findsNothing);
    expect(find.text('Đang tạm tắt nhận việc · Bật Nhận việc để tìm ca'), findsOneWidget);

    // Even if proposals exist in repository while offline, Radar MUST NOT show proposal card or popup
    proposalRepo.proposals = [_makeProposal('p-live-push', eventName: 'Sự Kiện Mới Tới')];
    container.invalidate(proposalsListProvider);
    for (var i = 0; i < 4; i++) {
      await tester.pump(const Duration(milliseconds: 40));
    }
    expect(find.text('Lời mời làm việc'), findsNothing);
    expect(find.text('Sự Kiện Mới Tới'), findsNothing);

    // Switch to List View -> shows only offline pause message, zero invites or nearby shifts
    await tester.tap(find.text('DS (0)'));
    await tester.pump();
    expect(find.text('Bạn đang tạm tắt Nhận việc'), findsOneWidget);
    expect(find.text('Lời mời làm việc (1)'), findsNothing);
    expect(find.text('Ca quanh bạn (1)'), findsNothing);
    expect(tester.takeException(), isNull);
  });

  testWidgets('removeShiftFromRadar immediately removes accepted shift from map selection and list view', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final radarRepo = _FakeJobRadarRepository()
      ..shifts = [
        _makeShift('s-accepted', eventName: 'Ngày làm việc'),
        _makeShift('s-other', eventName: 'Ca Còn Lại'),
      ];

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    container.read(jobRadarProvider.notifier).selectShift(radarRepo.shifts.first);
    await tester.pump();

    expect(find.text('DS (2)'), findsOneWidget);
    expect(find.text('Ngày làm việc'), findsWidgets);

    container.read(jobRadarProvider.notifier).removeShiftFromRadar('s-accepted');
    await tester.pump();

    expect(find.text('DS (1)'), findsOneWidget);
    expect(find.text('Ngày làm việc'), findsNothing);
    expect(find.text('Ca Còn Lại'), findsWidgets);
    expect(tester.takeException(), isNull);
  });

  testWidgets('Conflicting shift on Home Radar shows Bạn đã có ca nhận rồi across map card and list view', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final radarRepo = _FakeJobRadarRepository()
      ..shifts = [
        _makeShift('s-conflict', eventName: 'Sự Kiện Trùng Giờ', conflicting: true),
      ];

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    expect(find.text('Bạn đã có ca nhận rồi'), findsWidgets);
    expect(find.text('Nhận ca'), findsNothing);

    await tester.tap(find.text('DS (1)'));
    await tester.pump();
    expect(find.text('Bạn đã có ca nhận rồi'), findsWidgets);
    expect(tester.takeException(), isNull);
  });

  testWidgets('Non-emergency matching shifts are hidden from Radar (no Chờ lời mời card or marker)', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final radarRepo = _FakeJobRadarRepository()
      ..shifts = [
        _makeShift('s-normal', eventName: 'Sự Kiện Matching Thường', emergency: false),
      ];

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    // Should NOT show non-emergency shifts on map or card
    expect(find.text('Ca gần bạn'), findsNothing);
    expect(find.text('Sự Kiện Matching Thường'), findsNothing);
    expect(find.text('Chờ lời mời'), findsNothing);
    expect(find.text('Đang tìm ca quanh bạn'), findsOneWidget);
    expect(find.text('DS (0)'), findsOneWidget);
    expect(tester.takeException(), isNull);
  });

  testWidgets('Radar pins incoming matching proposals with coordinates and opens their details', (tester) async {
    final proposalRepo = _FakeProposalRepository();
    final radarRepo = _FakeJobRadarRepository();
    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    final incoming = JobProposalItem.fromJson({
      'proposalId': 'incoming',
      'shiftId': 'matching-shift',
      'eventName': 'Gala có vị trí',
      'venueLat': 10.785,
      'venueLng': '106.71',
      'hourlyWage': 80000,
    });
    final expired = JobProposalItem.fromJson({
      'proposalId': 'expired',
      'shiftId': 'expired-shift',
      'venueLat': 10.782,
      'venueLng': 106.705,
      'expiresAt': DateTime.now().subtract(const Duration(minutes: 2)).toIso8601String(),
    });
    proposalRepo.proposals = [incoming, expired, _makeProposal('without-location')];
    container.invalidate(proposalsListProvider);
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));

    final pin = find.byKey(const ValueKey('incoming'));
    expect(pin, findsOneWidget);
    expect(find.byKey(const ValueKey('expired')), findsNothing);
    expect(find.byKey(const ValueKey('without-location')), findsNothing);

    await tester.tap(find.descendant(of: pin, matching: find.byIcon(Icons.location_on_rounded)));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    expect(find.byType(JobProposalDetailBottomSheet), findsOneWidget);
    expect(proposalRepo.acceptCalled, isFalse);
    expect(radarRepo.appliedShiftIds, isEmpty);
    expect(tester.takeException(), isNull);
  });

  testWidgets('Tapping Nhận ca asks for yes/no confirmation before accepting proposal or shift', (tester) async {
    final proposalRepo = _FakeProposalRepository()
      ..proposals = [_makeProposal('p-confirm', eventName: 'Gala Xác Nhận')];
    final radarRepo = _FakeJobRadarRepository()
      ..shifts = [_makeShift('s-confirm', eventName: 'Ca Khẩn Cấp', emergency: true)];

    final container = await _pumpRadarScreen(tester, proposalRepo: proposalRepo, radarRepo: radarRepo);
    addTearDown(container.dispose);

    // 1. Tap Nhận ca on proposal -> dialog appears, API NOT called yet
    await tester.tap(find.text('Nhận ca'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    expect(find.text('Bạn có muốn nhận ca này không?'), findsOneWidget);
    expect(proposalRepo.acceptCalled, isFalse);

    // Choose "Không" -> dismisses without calling acceptProposal
    await tester.tap(find.text('Không'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    expect(find.text('Bạn có muốn nhận ca này không?'), findsNothing);
    expect(proposalRepo.acceptCalled, isFalse);

    // Tap Nhận ca again and choose "Có" -> calls acceptProposal
    await tester.tap(find.text('Nhận ca'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    await tester.tap(find.text('Có'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    expect(proposalRepo.acceptCalled, isTrue);

    // Clear acceptance toast/transition before checking emergency shift card
    await tester.pump(const Duration(seconds: 4));

    // 2. Now emergency shift is displayed; tap Nhận ca -> dialog appears before applyForShift
    await tester.tap(find.text('Nhận ca').last);
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    expect(find.text('Bạn có muốn nhận ca này không?'), findsOneWidget);
    expect(radarRepo.appliedShiftIds, isEmpty);

    await tester.tap(find.text('Không'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    expect(radarRepo.appliedShiftIds, isEmpty);

    await tester.tap(find.text('Nhận ca').last);
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    await tester.tap(find.text('Có'));
    for (var i = 0; i < 6; i++) {
      await tester.pump(const Duration(milliseconds: 50));
    }
    expect(radarRepo.appliedShiftIds, ['s-confirm']);
    await tester.pump(const Duration(seconds: 4));
    expect(tester.takeException(), isNull);
  });
}
