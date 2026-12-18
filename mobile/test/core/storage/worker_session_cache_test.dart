import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:cani/app/theme.dart';
import 'package:cani/core/storage/worker_session_cache.dart';
import 'package:cani/features/auth/data/auth_api.dart';
import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/models/user_dto.dart';
import 'package:cani/features/auth/providers/auth_provider.dart';
import 'package:cani/features/direct_chat/data/direct_chat_repository.dart';
import 'package:cani/features/direct_chat/models/direct_chat_models.dart';
import 'package:cani/features/direct_chat/providers/worker_direct_chat_provider.dart';
import 'package:cani/features/ekyc/data/ekyc_repository.dart';
import 'package:cani/features/ekyc/models/ekyc_models.dart';
import 'package:cani/features/ekyc/providers/ekyc_provider.dart';
import 'package:cani/features/job_proposals/data/proposal_repository.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_radar/widgets/job_radar_ekyc_banners.dart';

class _InMemoryStorage extends FlutterSecureStorage {
  _InMemoryStorage();

  final Map<String, String> values = {};

  @override
  Future<void> write({
    required String key,
    required String? value,
    AppleOptions? iOptions,
    AndroidOptions? aOptions,
    LinuxOptions? lOptions,
    WebOptions? webOptions,
    AppleOptions? mOptions,
    WindowsOptions? wOptions,
  }) async {
    if (value == null) {
      values.remove(key);
    } else {
      values[key] = value;
    }
  }

  @override
  Future<String?> read({
    required String key,
    AppleOptions? iOptions,
    AndroidOptions? aOptions,
    LinuxOptions? lOptions,
    WebOptions? webOptions,
    AppleOptions? mOptions,
    WindowsOptions? wOptions,
  }) async =>
      values[key];

  @override
  Future<void> delete({
    required String key,
    AppleOptions? iOptions,
    AndroidOptions? aOptions,
    LinuxOptions? lOptions,
    WebOptions? webOptions,
    AppleOptions? mOptions,
    WindowsOptions? wOptions,
  }) async {
    values.remove(key);
  }
}

class _DelayedAuthApi extends AuthApi {
  _DelayedAuthApi(this.user, {this.failNetwork = false, this.unauthorized = false}) : super(Dio());

  final UserDto user;
  final bool failNetwork;
  final bool unauthorized;

  @override
  Future<UserDto> getMe() async {
    await Future<void>.delayed(const Duration(milliseconds: 50));
    if (unauthorized) {
      final options = RequestOptions(path: '/auth/me');
      throw DioException.badResponse(
        statusCode: 401,
        requestOptions: options,
        response: Response<void>(requestOptions: options, statusCode: 401),
      );
    }
    if (failNetwork) {
      throw DioException.connectionTimeout(
        timeout: const Duration(seconds: 5),
        requestOptions: RequestOptions(path: '/auth/me'),
      );
    }
    return user;
  }
}

class _SlowEkycRepository implements EkycRepository {
  _SlowEkycRepository({this.statusToReturn});

  final EkycVerificationItem? statusToReturn;

  @override
  Future<EkycConsentPolicy> getConsentPolicy({String? token}) async => EkycConsentPolicy.fallback;

  @override
  Future<EkycVerificationItem?> getMyEkycStatus({String? token}) async {
    await Future<void>.delayed(const Duration(milliseconds: 80));
    return statusToReturn;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _StubDirectChatRepository implements DirectChatRepository {
  _StubDirectChatRepository({
    List<DirectChatConversation> conversationsToReturn = const [],
    this.failLoad = false,
  }) : _conversationsToReturn = conversationsToReturn;

  List<DirectChatConversation> _conversationsToReturn;
  bool failLoad;

  set conversations(List<DirectChatConversation> value) => _conversationsToReturn = value;

  @override
  Future<int> fetchUnreadCount() async {
    await Future<void>.delayed(const Duration(milliseconds: 5));
    if (failLoad) throw Exception('offline');
    return _conversationsToReturn.fold<int>(0, (sum, c) => sum + c.unreadCount);
  }

  @override
  Future<List<DirectChatConversation>> fetchMyConversations() async {
    await Future<void>.delayed(const Duration(milliseconds: 20));
    if (failLoad) {
      throw Exception('network timeout');
    }
    return _conversationsToReturn;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

class _StubProposalRepository implements ProposalRepository {
  _StubProposalRepository({
    List<ShiftAssignmentItem> assignments = const [],
    List<JobProposalItem> proposals = const [],
    this.fail = false,
  })  : _assignments = assignments,
        _proposals = proposals;

  final List<ShiftAssignmentItem> _assignments;
  final List<JobProposalItem> _proposals;
  bool fail;

  @override
  Future<List<ShiftAssignmentItem>> fetchAssignments({String? token}) async {
    await Future<void>.delayed(const Duration(milliseconds: 40));
    if (fail) throw const RepositoryException('offline');
    return _assignments;
  }

  @override
  Future<List<JobProposalItem>> fetchProposals({String? token}) async {
    await Future<void>.delayed(const Duration(milliseconds: 40));
    if (fail) throw const RepositoryException('offline');
    return _proposals;
  }

  @override
  dynamic noSuchMethod(Invocation invocation) => throw UnimplementedError();
}

void main() {
  const worker = UserDto(
    id: 'worker-42',
    email: 'worker42@cani.vn',
    fullName: 'Nguyễn Minh An',
    role: 'WORKER',
    status: 'ACTIVE',
    phone: '0901234567',
  );

  final approvedEkyc = EkycVerificationItem(
    verificationId: 'v-42',
    workerId: 'worker-42',
    workerName: 'Nguyễn Minh An',
    cccdNumberMasked: '********9876',
    fullName: 'Nguyễn Minh An',
    routingDecision: 'AUTO_APPROVED',
    routingReason: 'Hợp lệ',
    status: 'APPROVED',
    createdAt: DateTime.utc(2026, 12, 1),
  );

  test('WorkerSessionCache persists eKYC and radar prefs per userId and clears cleanly', () async {
    final storage = _InMemoryStorage();
    final cache = WorkerSessionCache(storage);

    await cache.saveCachedUser(worker);
    await cache.saveEkycStatus(worker.id, approvedEkyc);
    await cache.saveRadarPrefs(
      worker.id,
      const CachedRadarPrefs(
        isOnline: true,
        searchRadiusKm: 20,
        preferredLat: 10.77,
        preferredLng: 106.70,
        preferredAddress: 'Quận 1, TP.HCM',
        isRadarView: false,
      ),
    );

    expect((await cache.readCachedUser())?.fullName, 'Nguyễn Minh An');
    expect((await cache.readEkycStatus(worker.id))?.isApproved, isTrue);
    expect((await cache.readEkycStatus('other-user')), isNull);

    final prefs = await cache.readRadarPrefs(worker.id);
    expect(prefs?.isOnline, isTrue);
    expect(prefs?.searchRadiusKm, 20);
    expect(prefs?.preferredAddress, 'Quận 1, TP.HCM');
    expect(prefs?.isRadarView, isFalse);

    await cache.clearUserSnapshots(worker.id);
    expect(await cache.readCachedUser(), isNull);
    expect(await cache.readEkycStatus(worker.id), isNull);
    expect(await cache.readRadarPrefs(worker.id), isNull);
  });

  test('AuthNotifier hydrates cached user immediately and keeps session during network timeout', () async {
    final storage = _InMemoryStorage();
    final cache = WorkerSessionCache(storage);
    await storage.write(key: 'cani_token', value: 'valid-jwt');
    await cache.saveCachedUser(worker);

    final repo = AuthRepository(_DelayedAuthApi(worker, failNetwork: true), storage);
    final notifier = AuthNotifier(repo, Dio(), cache: cache);

    await Future<void>.delayed(const Duration(milliseconds: 5));
    expect(notifier.state.isLoading, isFalse);
    expect(notifier.state.isAuthenticated, isTrue);
    expect(notifier.state.user?.id, worker.id);

    // Sau khi /me timeout mạng -> vẫn giữ session hợp lệ
    await Future<void>.delayed(const Duration(milliseconds: 80));
    expect(notifier.state.isAuthenticated, isTrue);
    expect(storage.values['cani_token'], 'valid-jwt');
  });

  test('AuthNotifier clears cached snapshots when /me returns 401', () async {
    final storage = _InMemoryStorage();
    final cache = WorkerSessionCache(storage);
    await storage.write(key: 'cani_token', value: 'expired-jwt');
    await cache.saveCachedUser(worker);
    await cache.saveEkycStatus(worker.id, approvedEkyc);

    final repo = AuthRepository(_DelayedAuthApi(worker, unauthorized: true), storage);
    final notifier = AuthNotifier(repo, Dio(), cache: cache);

    await Future<void>.delayed(const Duration(milliseconds: 80));
    expect(notifier.state.isAuthenticated, isFalse);
    expect(await cache.readCachedUser(), isNull);
    expect(await cache.readEkycStatus(worker.id), isNull);
  });

  testWidgets('JobRadarEkycWarningBanner stays hidden while unresolved and hides immediately from cache when approved', (tester) async {
    final storage = _InMemoryStorage();
    final cache = WorkerSessionCache(storage);
    await storage.write(key: 'cani_token', value: 'valid-jwt');
    await cache.saveCachedUser(worker);
    await cache.saveEkycStatus(worker.id, approvedEkyc);

    final authRepo = AuthRepository(_DelayedAuthApi(worker), storage);
    final ekycRepo = _SlowEkycRepository(statusToReturn: approvedEkyc);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          workerSessionCacheProvider.overrideWithValue(cache),
          authRepositoryProvider.overrideWithValue(authRepo),
          ekycRepositoryProvider.overrideWithValue(ekycRepo),
        ],
        child: MaterialApp(
          theme: AppTheme.light,
          home: const Scaffold(
            body: Column(
              children: [
                JobRadarEkycWarningBanner(),
              ],
            ),
          ),
        ),
      ),
    );

    // Frame đầu tiên lúc chưa check xong API -> không bao giờ nháy chữ "Chưa Xác Thực"
    await tester.pump();
    expect(find.textContaining('Chưa Xác Thực'), findsNothing);

    await tester.pump(const Duration(milliseconds: 20));
    expect(find.textContaining('Chưa Xác Thực'), findsNothing);

    // Đợi các delayed future kết thúc sạch
    await tester.pump(const Duration(milliseconds: 120));
  });

  test('WorkerSessionCache round-trips assignments, proposals, conversations and clears them', () async {
    final storage = _InMemoryStorage();
    final cache = WorkerSessionCache(storage);

    final assignment = ShiftAssignmentItem(
      assignmentId: 'asg-1',
      shiftId: 'sh-1',
      eventId: 'ev-1',
      eventName: 'Hội chợ Xuân',
      eoId: 'eo-1',
      eoName: 'Ban Tổ Chức A',
      eoVerified: true,
      eoRatingAvg: 4.9,
      venueAddress: '123 Lê Lợi, Q1',
      jobType: 'Bán hàng',
      startTime: DateTime.utc(2026, 12, 20, 8, 0),
      endTime: DateTime.utc(2026, 12, 20, 12, 0),
      requiredSkillNames: const ['Giao tiếp'],
      confirmedPerformedSkillName: 'Lễ tân',
      hourlyWage: 50000,
      totalPay: 200000,
      status: 'CONFIRMED',
      declaredAmount: 0,
    );
    final proposal = JobProposalItem(
      proposalId: 'prop-1',
      shiftId: 'sh-2',
      eventId: 'ev-2',
      eventName: 'Gala Cuối Năm',
      eoName: 'EO B',
      eoVerified: true,
      venueAddress: '45 Nguyễn Huệ',
      venueLat: 10.774,
      venueLng: 106.703,
      jobType: 'Lễ tân',
      description: 'Đón khách VIP',
      startTime: DateTime.utc(2026, 12, 21, 9, 0),
      endTime: DateTime.utc(2026, 12, 21, 13, 0),
      expiresAt: DateTime.utc(2026, 12, 21, 8, 0),
      requiredSkillNames: const ['Lễ tân'],
      confirmedPerformedSkillName: 'Lễ tân',
      hourlyWage: 60000,
      allowance: 20000,
      totalEstimatedPay: 260000,
      matchScore: 95,
      status: 'PENDING',
      emergency: true,
      emergencyBonus: 30000,
    );
    final conv = DirectChatConversation(
      id: 'conv-1',
      type: 'SHIFT',
      shiftId: 'sh-1',
      shiftCode: 'CA-01',
      shiftName: 'Ca sáng',
      targetUserId: 'eo-1',
      targetUserName: 'Anh Nam EO',
      lastMessagePreview: 'Nhớ có mặt trước 15 phút nhé',
      lastMessageAt: DateTime.utc(2026, 12, 18, 10, 30),
      unreadCount: 2,
    );

    await cache.saveAssignments(worker.id, [assignment]);
    await cache.saveProposals(worker.id, [proposal]);
    await cache.saveConversations(worker.id, [conv]);

    final readAsg = await cache.readAssignments(worker.id);
    final readProp = await cache.readProposals(worker.id);
    final readConv = await cache.readConversations(worker.id);

    expect(readAsg, hasLength(1));
    expect(readAsg!.first.assignmentId, 'asg-1');
    expect(readAsg.first.confirmedPerformedSkillName, 'Lễ tân');
    expect(readAsg.first.eoVerified, isTrue);

    expect(readProp, hasLength(1));
    expect(readProp!.first.proposalId, 'prop-1');
    expect(readProp.first.confirmedPerformedSkillName, 'Lễ tân');
    expect(readProp.first.emergency, isTrue);
    expect(readProp.first.emergencyBonus, 30000);

    expect(readConv, hasLength(1));
    expect(readConv!.first.id, 'conv-1');
    expect(readConv.first.unreadCount, 2);
    expect(readConv.first.lastMessagePreview, 'Nhớ có mặt trước 15 phút nhé');

    expect(await cache.readAssignments('other-user'), isNull);
    expect(await cache.readProposals('other-user'), isNull);
    expect(await cache.readConversations('other-user'), isNull);

    await cache.clearUserSnapshots(worker.id);
    expect(await cache.readAssignments(worker.id), isNull);
    expect(await cache.readProposals(worker.id), isNull);
    expect(await cache.readConversations(worker.id), isNull);
  });

  test('WorkerDirectChatNotifier hydrates cached conversations and keeps them on network error', () async {
    final storage = _InMemoryStorage();
    final cache = WorkerSessionCache(storage);
    final cachedConv = DirectChatConversation(
      id: 'conv-cached',
      type: 'DIRECT',
      targetUserName: 'BTC Cũ',
      lastMessagePreview: 'Tin nhắn cũ',
      unreadCount: 1,
    );
    await cache.saveConversations(worker.id, [cachedConv]);

    final repo = _StubDirectChatRepository(failLoad: true);
    final notifier = WorkerDirectChatNotifier(
      repo,
      isAuthenticated: true,
      cache: cache,
      userId: worker.id,
    );
    addTearDown(notifier.disposePoller);

    await Future<void>.delayed(const Duration(milliseconds: 5));
    expect(notifier.state.conversations, hasLength(1));
    expect(notifier.state.conversations.first.id, 'conv-cached');
    expect(notifier.state.unreadCount, 1);

    // Khi refresh thất bại vẫn giữ cache và không đẩy lỗi che UI
    await notifier.loadConversations();
    expect(notifier.state.conversations, hasLength(1));
    expect(notifier.state.conversations.first.id, 'conv-cached');
    expect(notifier.state.errorMessage, isNull);

    // Khi mạng ổn định lại -> cập nhật dữ liệu mới và lưu xuống cache
    repo.failLoad = false;
    repo.conversations = [
      const DirectChatConversation(
        id: 'conv-fresh',
        type: 'DIRECT',
        targetUserName: 'BTC Mới',
        lastMessagePreview: 'Tin nhắn mới',
        unreadCount: 3,
      ),
    ];
    await notifier.loadConversations();
    await Future<void>.delayed(const Duration(milliseconds: 10));
    expect(notifier.state.conversations.first.id, 'conv-fresh');
    expect(notifier.state.unreadCount, 3);
    final persisted = await cache.readConversations(worker.id);
    expect(persisted?.first.id, 'conv-fresh');
  });

  test('cachedAssignmentsProvider & cachedProposalsProvider hydrate early and backstop network failure', () async {
    final storage = _InMemoryStorage();
    final cache = WorkerSessionCache(storage);
    await storage.write(key: 'cani_token', value: 'valid-jwt');
    await cache.saveCachedUser(worker);

    final cachedAssignment = ShiftAssignmentItem(
      assignmentId: 'asg-cache',
      shiftId: 'sh-c',
      eventId: 'ev-c',
      eventName: 'Ca đã lưu',
      venueAddress: 'Q1',
      jobType: 'Hỗ trợ',
      startTime: DateTime.now().add(const Duration(hours: 2)),
      endTime: DateTime.now().add(const Duration(hours: 6)),
      hourlyWage: 40000,
      totalPay: 160000,
      status: 'CONFIRMED',
      declaredAmount: 0,
    );
    final cachedProposal = JobProposalItem(
      proposalId: 'prop-cache',
      shiftId: 'sh-p',
      eventId: 'ev-p',
      eventName: 'Lời mời đã lưu',
      venueAddress: 'Q3',
      jobType: 'Lễ tân',
      description: 'Đón khách',
      startTime: DateTime.now().add(const Duration(days: 1)),
      endTime: DateTime.now().add(const Duration(days: 1, hours: 4)),
      expiresAt: DateTime.now().add(const Duration(hours: 3)),
      hourlyWage: 50000,
      allowance: 0,
      totalEstimatedPay: 200000,
      matchScore: 90,
      status: 'PENDING',
    );
    await cache.saveAssignments(worker.id, [cachedAssignment]);
    await cache.saveProposals(worker.id, [cachedProposal]);

    final authRepo = AuthRepository(_DelayedAuthApi(worker, failNetwork: true), storage);
    final proposalRepo = _StubProposalRepository(fail: true);

    final container = ProviderContainer(
      overrides: [
        workerSessionCacheProvider.overrideWithValue(cache),
        authRepositoryProvider.overrideWithValue(authRepo),
        proposalRepositoryProvider.overrideWithValue(proposalRepo),
      ],
    );
    addTearDown(container.dispose);

    // Đọc auth + cached feeds trước khi server trả kết quả
    container.read(authStateProvider);
    await Future<void>.delayed(const Duration(milliseconds: 5));
    expect(container.read(authStateProvider).user?.id, worker.id);

    container.read(cachedAssignmentsProvider);
    container.read(cachedProposalsProvider);
    await Future<void>.delayed(const Duration(milliseconds: 5));

    expect(container.read(cachedAssignmentsProvider)?.first.assignmentId, 'asg-cache');
    expect(container.read(cachedProposalsProvider)?.first.proposalId, 'prop-cache');

    // Khi API lỗi -> FutureProvider vẫn fallback về dữ liệu cache thay vì []
    final asgResult = await container.read(assignmentsListProvider.future);
    final propResult = await container.read(proposalsListProvider.future);
    expect(asgResult.first.assignmentId, 'asg-cache');
    expect(propResult.first.proposalId, 'prop-cache');

    // Khi có mạng trở lại -> refresh cập nhật state lẫn cache cục bộ
    final freshAssignment = ShiftAssignmentItem(
      assignmentId: 'asg-fresh',
      shiftId: 'sh-f',
      eventId: 'ev-f',
      eventName: 'Ca mới nhất',
      venueAddress: 'Q1',
      jobType: 'Hỗ trợ',
      startTime: cachedAssignment.startTime,
      endTime: cachedAssignment.endTime,
      hourlyWage: 60000,
      totalPay: 240000,
      status: 'CONFIRMED',
      declaredAmount: 0,
    );
    final freshProposal = JobProposalItem(
      proposalId: 'prop-fresh',
      shiftId: 'sh-pf',
      eventId: 'ev-pf',
      eventName: 'Lời mời mới',
      venueAddress: 'Q7',
      jobType: 'Pha chế',
      description: 'Quầy VIP',
      startTime: cachedProposal.startTime,
      endTime: cachedProposal.endTime,
      expiresAt: cachedProposal.expiresAt,
      hourlyWage: 70000,
      allowance: 0,
      totalEstimatedPay: 280000,
      matchScore: 98,
      status: 'PENDING',
    );
    final freshRepo = _StubProposalRepository(
      assignments: [freshAssignment],
      proposals: [freshProposal],
    );
    final container2 = ProviderContainer(
      overrides: [
        workerSessionCacheProvider.overrideWithValue(cache),
        authRepositoryProvider.overrideWithValue(authRepo),
        proposalRepositoryProvider.overrideWithValue(freshRepo),
      ],
    );
    addTearDown(container2.dispose);
    container2.read(authStateProvider);
    await Future<void>.delayed(const Duration(milliseconds: 5));

    final updatedAsg = await container2.read(assignmentsListProvider.future);
    final updatedProp = await container2.read(proposalsListProvider.future);
    await Future<void>.delayed(const Duration(milliseconds: 10));

    expect(updatedAsg.first.assignmentId, 'asg-fresh');
    expect(updatedProp.first.proposalId, 'prop-fresh');
    expect((await cache.readAssignments(worker.id))?.first.assignmentId, 'asg-fresh');
    expect((await cache.readProposals(worker.id))?.first.proposalId, 'prop-fresh');
  });
}
