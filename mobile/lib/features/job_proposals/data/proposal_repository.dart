import 'dart:async';
import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/core/storage/worker_session_cache.dart';
import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/features/auth/providers/auth_provider.dart';
import '../models/dispute_models.dart';
import '../models/invite_preview.dart';
import '../models/proposal_models.dart';

class RepositoryException implements Exception {
  final String message;
  final dynamic originalError;

  const RepositoryException(this.message, [this.originalError]);

  @override
  String toString() => message;
}

class CachedFeedNotifier<T> extends StateNotifier<List<T>?> {
  CachedFeedNotifier({
    required String? userId,
    required Future<List<T>?> Function(String userId) reader,
    required Future<void> Function(String userId, List<T> items) writer,
  })  : _userId = userId,
        _reader = reader,
        _writer = writer,
        super(null) {
    unawaited(_hydrate());
  }

  final String? _userId;
  final Future<List<T>?> Function(String userId) _reader;
  final Future<void> Function(String userId, List<T> items) _writer;
  bool _hasServerData = false;

  Future<void> _hydrate() async {
    final uid = _userId;
    if (uid == null || uid.trim().isEmpty) return;
    final cached = await _reader(uid);
    if (!mounted || _hasServerData || cached == null) return;
    state = cached;
  }

  void updateFromServer(List<T> items) {
    _hasServerData = true;
    state = items;
    final uid = _userId;
    if (uid != null && uid.trim().isNotEmpty) {
      unawaited(_writer(uid, items));
    }
  }
}

final cachedAssignmentsProvider = StateNotifierProvider<
    CachedFeedNotifier<ShiftAssignmentItem>, List<ShiftAssignmentItem>?>((ref) {
  final userId = ref.watch(
    authStateProvider.select((s) => s.isAuthenticated ? s.user?.id : null),
  );
  final cache = ref.watch(workerSessionCacheProvider);
  return CachedFeedNotifier<ShiftAssignmentItem>(
    userId: userId,
    reader: cache.readAssignments,
    writer: cache.saveAssignments,
  );
});

final cachedProposalsProvider = StateNotifierProvider<
    CachedFeedNotifier<JobProposalItem>, List<JobProposalItem>?>((ref) {
  final userId = ref.watch(
    authStateProvider.select((s) => s.isAuthenticated ? s.user?.id : null),
  );
  final cache = ref.watch(workerSessionCacheProvider);
  return CachedFeedNotifier<JobProposalItem>(
    userId: userId,
    reader: cache.readProposals,
    writer: cache.saveProposals,
  );
});

final proposalRepositoryProvider = Provider<ProposalRepository>((ref) {
  final dio = ref.watch(dioProvider);
  return ProposalRepository(dio);
});

final assignmentsListProvider = FutureProvider<List<ShiftAssignmentItem>>((ref) async {
  final repo = ref.watch(proposalRepositoryProvider);
  final userId = ref.watch(
    authStateProvider.select((s) => s.isAuthenticated ? s.user?.id : null),
  );
  try {
    final items = await repo.fetchAssignments();
    if (userId != null && userId.trim().isNotEmpty) {
      ref.read(cachedAssignmentsProvider.notifier).updateFromServer(items);
    }
    return items;
  } catch (_) {
    if (userId != null && userId.trim().isNotEmpty) {
      final inMemory = ref.read(cachedAssignmentsProvider);
      if (inMemory != null) return inMemory;
      final fromCache = await ref.read(workerSessionCacheProvider).readAssignments(userId);
      if (fromCache != null) return fromCache;
    }
    return const [];
  }
});

final proposalsListProvider = FutureProvider<List<JobProposalItem>>((ref) async {
  final repo = ref.watch(proposalRepositoryProvider);
  final userId = ref.watch(
    authStateProvider.select((s) => s.isAuthenticated ? s.user?.id : null),
  );
  try {
    final items = await repo.fetchProposals();
    if (userId != null && userId.trim().isNotEmpty) {
      ref.read(cachedProposalsProvider.notifier).updateFromServer(items);
    }
    return items;
  } catch (_) {
    if (userId != null && userId.trim().isNotEmpty) {
      final inMemory = ref.read(cachedProposalsProvider);
      if (inMemory != null) return inMemory;
      final fromCache = await ref.read(workerSessionCacheProvider).readProposals(userId);
      if (fromCache != null) return fromCache;
    }
    return const [];
  }
});

final myDisputesListProvider = FutureProvider<List<WorkerDisputeItem>>((ref) async {
  final repo = ref.watch(proposalRepositoryProvider);
  return repo.fetchMyDisputes();
});

/// Thống kê thu nhập và tích lũy thực chiến của Worker (UC-60 / UC-64)
final incomeSummaryProvider = FutureProvider<WorkerIncomeSummary>((ref) async {
  final repo = ref.watch(proposalRepositoryProvider);
  try {
    return await repo.fetchIncomeSummary();
  } catch (_) {
    return const WorkerIncomeSummary();
  }
});

/// Quản lý Tab con tại màn hình Ca Làm (0: Đang làm & Sắp tới, 1: Lịch sử ca làm)
final assignmentsSubTabProvider = StateProvider<int>((ref) => 0);
class ProposalRepository {
  final Dio _dio;

  ProposalRepository(this._dio);

  String _extractErrorMessage(dynamic error, String fallback) {
    return AppErrorFormatter.format(error, fallback: fallback);
  }

  // Lấy các đề xuất việc làm đang chờ Worker phản hồi
  Future<List<JobProposalItem>> fetchProposals({String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.get('/v1/workers/proposals', options: options);
      if (response.data != null && response.data['data'] != null) {
        final List list = response.data['data'];
        return list.map((item) => JobProposalItem.fromJson(item)).toList();
      }
      return [];
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải danh sách lời mời việc làm.'), e);
    }
  }

  // Chấp nhận ca làm việc
  Future<bool> acceptProposal(String proposalId, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.post('/v1/workers/proposals/$proposalId/accept', options: options);
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Chấp nhận ca làm việc thất bại.'), e);
    }
  }

  // Từ chối lời mời
  Future<bool> rejectProposal(String proposalId, String reason, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.post(
        '/v1/workers/proposals/$proposalId/reject',
        queryParameters: {'reason': reason},
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Từ chối ca làm việc thất bại.'), e);
    }
  }

  // Lấy các ca làm việc của Worker
  Future<List<ShiftAssignmentItem>> fetchAssignments({String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.get('/v1/workers/assignments', options: options);
      if (response.data != null && response.data['data'] != null) {
        final List list = response.data['data'];
        return list.map((item) => ShiftAssignmentItem.fromJson(item)).toList();
      }
      return [];
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải danh sách ca làm việc của bạn.'), e);
    }
  }

  // Worker Xác nhận tình trạng nhận tiền lương trực tiếp (Mục 12 SRS)
  Future<bool> confirmPayment(
    String assignmentId,
    String confirmStatus,
    String comment, {
    double? receivedAmount,
    String? token,
  }) async {
    try {
      // Ánh xạ trạng thái từ Domain/UI (PaymentStatus) sang Payload backend (DirectPaymentService)
      // UI: CONFIRMED_FULL -> Backend: RECEIVED_FULL
      // UI: CONFIRMED_PARTIAL -> Backend: RECEIVED_PARTIAL
      final apiStatus = switch (confirmStatus) {
        'CONFIRMED_FULL' => 'RECEIVED_FULL',
        'CONFIRMED_PARTIAL' => 'RECEIVED_PARTIAL',
        _ => confirmStatus,
      };

      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final payload = <String, dynamic>{
        'confirmStatus': apiStatus,
        'comment': comment,
      };
      if (receivedAmount != null && receivedAmount > 0) {
        payload['receivedAmount'] = receivedAmount;
      }
      final response = await _dio.post(
        '/v1/payments/worker/confirm/$assignmentId',
        data: payload,
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Xác nhận tình trạng thanh toán thất bại.'), e);
    }
  }

  // Quét QR Check-in điểm danh vào ca làm việc
  Future<AttendanceCheckResult> checkin({
    required String assignmentId,
    required String qrContent,
    double? lat,
    double? lng,
    String? token,
  }) async {
    try {
      final options = Options(
        headers: token != null ? {'Authorization': 'Bearer $token'} : null,
      );
      final response = await _dio.post(
        '/v1/workers/assignments/$assignmentId/checkin',
        data: {
          'qrContent': qrContent,
          'lat': lat,
          'lng': lng,
        },
        options: options,
      );
      if (response.data != null && response.data['data'] != null) {
        return AttendanceCheckResult.fromJson(response.data['data']);
      }
      return AttendanceCheckResult(
        assignmentId: assignmentId,
        message: 'Điểm danh vào ca thành công!',
      );
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Điểm danh vào ca thất bại. Vui lòng quét lại mã QR.'), e);
    }
  }

  // Quét QR Check-out hoàn thành ca làm việc
  Future<AttendanceCheckResult> checkout({
    required String assignmentId,
    required String qrContent,
    double? lat,
    double? lng,
    String? proofImageUrl,
    String? token,
  }) async {
    try {
      final options = Options(
        headers: token != null ? {'Authorization': 'Bearer $token'} : null,
      );
      final response = await _dio.post(
        '/v1/workers/assignments/$assignmentId/checkout',
        data: {
          'qrContent': qrContent,
          'lat': lat,
          'lng': lng,
          if (proofImageUrl != null && proofImageUrl.isNotEmpty) 'proofImageUrl': proofImageUrl,
        },
        options: options,
      );
      if (response.data != null && response.data['data'] != null) {
        return AttendanceCheckResult.fromJson(response.data['data']);
      }
      return AttendanceCheckResult(
        assignmentId: assignmentId,
        message: 'Điểm danh kết ca thành công!',
      );
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Điểm danh kết ca thất bại. Vui lòng quét lại mã QR.'), e);
    }
  }

  // Tải ảnh bằng chứng trực tiếp từ bytes Camera
  Future<String> uploadProofBytes(Uint8List bytes, String fileName, {String? token}) async {
    try {
      final formData = FormData.fromMap({
        'file': MultipartFile.fromBytes(
          bytes,
          filename: fileName,
          contentType: DioMediaType('image', 'jpeg'),
        ),
      });
      final options = Options(
        headers: token != null ? {'Authorization': 'Bearer $token'} : null,
      );
      final response = await _dio.post(
        '/v1/workers/upload-proof',
        data: formData,
        options: options,
      );
      if (response.data != null && response.data['data'] != null && response.data['data']['url'] != null) {
        return response.data['data']['url'] as String;
      }
      throw RepositoryException('Không nhận được đường dẫn ảnh sau khi tải lên.');
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Tải ảnh bằng chứng thất bại. Vui lòng thử lại.'), e);
    }
  }

  // UC-25: Lấy lịch rảnh tuần cố định của Worker
  Future<List<WorkerAvailabilitySlot>> fetchAvailability({String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.get('/v1/workers/availability', options: options);
      if (response.data != null && response.data['data'] != null) {
        final List list = response.data['data'];
        return list.map((item) => WorkerAvailabilitySlot.fromJson(item)).toList();
      }
      return [];
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải lịch rảnh của bạn.'), e);
    }
  }

  // UC-25: Cập nhật lịch rảnh tuần cố định
  Future<bool> updateAvailability(List<WorkerAvailabilitySlot> schedules, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.put(
        '/v1/workers/availability',
        data: {
          'schedules': schedules.map((s) => s.toJson()).toList(),
        },
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Cập nhật lịch rảnh thất bại.'), e);
    }
  }

  // UC-26 & UC-34: Lấy tiêu chí tìm việc (Bán kính, lương tối thiểu, khu vực)
  Future<WorkerPreferencesModel> fetchPreferences({String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.get('/v1/workers/preferences', options: options);
      if (response.data != null && response.data['data'] != null) {
        return WorkerPreferencesModel.fromJson(response.data['data']);
      }
      return const WorkerPreferencesModel();
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải cài đặt tiêu chí tìm việc.'), e);
    }
  }

  // UC-26 & UC-34: Cập nhật tiêu chí tìm việc
  Future<bool> updatePreferences(WorkerPreferencesModel prefs, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.put(
        '/v1/workers/preferences',
        data: prefs.toJson(),
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Cập nhật tiêu chí tìm việc thất bại.'), e);
    }
  }

  // UC-53: Worker hủy ca làm việc đã nhận
  Future<bool> cancelAssignment(String assignmentId, String reason, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.post(
        '/v1/workers/assignments/$assignmentId/cancel',
        queryParameters: {'reason': reason},
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Hủy ca làm việc thất bại.'), e);
    }
  }

  // UC-45: Lấy danh sách checklist đầu việc trong ca
  Future<List<ShiftChecklistItem>> fetchChecklist(String assignmentId, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.get('/v1/workers/assignments/$assignmentId/checklist', options: options);
      if (response.data != null && response.data['data'] != null) {
        final List list = response.data['data'];
        return list.map((item) => ShiftChecklistItem.fromJson(item)).toList();
      }
      return const [];
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải danh sách đầu việc ca làm.'), e);
    }
  }

  // UC-45: Cập nhật tiến độ checklist đầu việc
  Future<bool> updateChecklist(String assignmentId, List<ShiftChecklistItem> items, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.put(
        '/v1/workers/assignments/$assignmentId/checklist',
        data: {
          'items': items.map((i) => i.toJson()).toList(),
        },
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Cập nhật danh sách đầu việc thất bại.'), e);
    }
  }

  // Nộp hoặc cập nhật ảnh bằng chứng nghiệm thu ca làm cho EO kiểm tra trước khi duyệt công
  Future<bool> submitAssignmentProof(String assignmentId, String? proofImageUrl, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.put(
        '/v1/workers/assignments/$assignmentId/proof',
        data: {'proofImageUrl': proofImageUrl ?? ''},
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Lưu ảnh bằng chứng nghiệm thu thất bại.'), e);
    }
  }

  // UC-69: Worker đánh giá Ban tổ chức sau ca làm việc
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
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.post(
        '/v1/workers/assignments/$assignmentId/reviews',
        data: {
          'rating': rating,
          'criteriaWorkEnvironment': criteriaWorkEnvironment,
          'criteriaSupport': criteriaSupport,
          'criteriaPaymentTiming': criteriaPaymentTiming,
          'comment': comment,
          'tags': tags,
        },
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Gửi đánh giá Ban tổ chức thất bại.'), e);
    }
  }

  // UC-60 & UC-64: Thống kê thu nhập và ví làm việc
  Future<WorkerIncomeSummary> fetchIncomeSummary({String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.get('/v1/workers/income-summary', options: options);
      if (response.data != null && response.data['data'] != null) {
        return WorkerIncomeSummary.fromJson(response.data['data']);
      }
      return const WorkerIncomeSummary();
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải thống kê thu nhập.'), e);
    }
  }

  Future<InvitePreview> fetchInvitePreview(String code) async {
    const fallback = 'Không thể tải thông tin sự kiện từ mã mời này.';
    final encodedCode = Uri.encodeComponent(code.trim().toUpperCase());
    try {
      final response = await _dio.get<Map<String, Object?>>('/v1/invites/$encodedCode');
      final data = response.data?['data'];
      if (data is Map<String, Object?>) {
        final preview = InvitePreview.fromJson(data);
        if (preview.eventName.isNotEmpty) return preview;
      }
    } on DioException catch (error) {
      throw RepositoryException(_extractErrorMessage(error, fallback), error);
    } on TypeError catch (error) {
      throw RepositoryException(fallback, error);
    }
    throw const RepositoryException(fallback);
  }

  // UC-73: Worker tham gia ca làm việc qua Mã mời hoặc Quét QR mời (Invite Mode)
  Future<bool> joinViaInviteCode(String code, {String? token}) async {
    try {
      final options = token != null ? Options(headers: {'Authorization': 'Bearer $token'}) : null;
      final response = await _dio.post(
        '/v1/workers/invites/join',
        data: {'code': code.trim().toUpperCase()},
        options: options,
      );
      return response.statusCode == 200;
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tham gia ca qua mã mời này.'), e);
    }
  }

  // Chat trực tiếp trong Ca làm việc giữa Worker và EO (Ban tổ chức)
  Future<List<ShiftChatMessageItem>> fetchShiftChatMessages(String shiftId) async {
    try {
      final response = await _dio.post('/v1/chat/shift/$shiftId');
      if (response.data != null && response.data['data'] != null) {
        final data = response.data['data'] as Map<String, dynamic>;
        final conv = data['conversation'] as Map<String, dynamic>?;
        final rawMessages = data['messages'] as List<dynamic>?;
        final convShiftCode = conv?['shiftCode']?.toString();
        final convShiftName = conv?['shiftName']?.toString();

        if (rawMessages != null) {
          return rawMessages.map((item) {
            final m = item as Map<String, dynamic>;
            return ShiftChatMessageItem(
              id: m['id']?.toString() ?? '',
              senderId: m['senderId']?.toString() ?? '',
              senderRole: m['senderRole']?.toString() ?? 'USER',
              senderName: m['senderName']?.toString() ?? 'Người dùng',
              messageText: m['messageText']?.toString() ?? '',
              attachmentUrl: m['attachmentUrl']?.toString(),
              shiftId: shiftId,
              shiftCode: convShiftCode,
              shiftName: convShiftName,
              createdAt: m['createdAt'] != null
                  ? (DateTime.tryParse(m['createdAt'].toString())?.toLocal() ?? DateTime.now())
                  : DateTime.now(),
            );
          }).toList();
        }
      }
      return const [];
    } catch (_) {
      return const [];
    }
  }

  Future<ShiftChatMessageItem> sendShiftChatMessage({
    required String shiftId,
    required String messageText,
    String? attachmentUrl,
  }) async {
    try {
      final initRes = await _dio.post('/v1/chat/shift/$shiftId');
      String? conversationId;
      String? shiftCode;
      String? shiftName;
      if (initRes.data != null && initRes.data['data'] != null) {
        final conv = initRes.data['data']['conversation'] as Map<String, dynamic>?;
        conversationId = conv?['id']?.toString();
        shiftCode = conv?['shiftCode']?.toString();
        shiftName = conv?['shiftName']?.toString();
      }

      if (conversationId != null) {
        final res = await _dio.post(
          '/v1/chat/conversations/$conversationId/messages',
          data: {
            'messageText': messageText.trim(),
            'attachmentUrl': attachmentUrl,
          },
        );
        if (res.data != null && res.data['data'] is Map<String, dynamic>) {
          final m = res.data['data'] as Map<String, dynamic>;
          return ShiftChatMessageItem(
            id: m['id']?.toString() ?? '',
            senderId: m['senderId']?.toString() ?? '',
            senderRole: m['senderRole']?.toString() ?? 'WORKER',
            senderName: m['senderName']?.toString() ?? 'Tôi',
            messageText: m['messageText']?.toString() ?? messageText.trim(),
            shiftId: shiftId,
            shiftCode: shiftCode,
            shiftName: shiftName,
            createdAt: DateTime.now(),
          );
        }
      }

      return ShiftChatMessageItem(
        id: 'local-${DateTime.now().millisecondsSinceEpoch}',
        senderId: '',
        senderRole: 'WORKER',
        senderName: 'Tôi',
        messageText: messageText.trim(),
        shiftId: shiftId,
        createdAt: DateTime.now(),
      );
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể gửi tin nhắn.'), e);
    }
  }

  // Lấy hồ sơ công khai của Nhà tổ chức sự kiện (EO)
  Future<EoPublicProfileData> fetchEoPublicProfile(String eoId) async {
    try {
      final response = await _dio.get('/v1/eo/$eoId/public-profile');
      final data = response.data;
      if (data != null && data['data'] is Map<String, dynamic>) {
        return EoPublicProfileData.fromJson(data['data'] as Map<String, dynamic>);
      }
      throw const RepositoryException('Không có dữ liệu hồ sơ Nhà tổ chức.');
    } catch (e) {
      if (e is RepositoryException) rethrow;
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải hồ sơ Nhà tổ chức.'), e);
    }
  }

  // Lấy danh sách tranh chấp / khiếu nại của tôi
  Future<List<WorkerDisputeItem>> fetchMyDisputes() async {
    try {
      final response = await _dio.get('/v1/disputes/my');
      final data = response.data;
      if (data != null && data['data'] is List) {
        return (data['data'] as List)
            .whereType<Map<String, dynamic>>()
            .map((e) => WorkerDisputeItem.fromJson(e))
            .toList();
      }
      return [];
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải danh sách khiếu nại.'), e);
    }
  }

  // Lấy danh sách ca làm việc đủ điều kiện để gửi khiếu nại
  Future<List<DisputeEligibleAssignmentItem>> fetchEligibleAssignmentsForDispute() async {
    try {
      final response = await _dio.get('/v1/disputes/my-assignments');
      final data = response.data;
      if (data != null && data['data'] is List) {
        return (data['data'] as List)
            .whereType<Map<String, dynamic>>()
            .map(DisputeEligibleAssignmentItem.fromJson)
            .toList();
      }
      return [];
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải danh sách ca làm việc.'), e);
    }
  }

  // Tạo mới khiếu nại tranh chấp
  Future<WorkerDisputeItem> createDispute(CreateDisputePayload payload) async {
    try {
      final response = await _dio.post('/v1/disputes', data: payload.toJson());
      final data = response.data;
      if (data != null && data['data'] is Map<String, dynamic>) {
        return WorkerDisputeItem.fromJson(data['data'] as Map<String, dynamic>);
      }
      return WorkerDisputeItem(
        id: 'local-${DateTime.now().millisecondsSinceEpoch}',
        assignmentId: payload.assignmentId,
        type: payload.type,
        status: 'OPEN',
        title: payload.title,
        description: payload.description,
        evidence: payload.evidence,
        createdAt: DateTime.now(),
      );
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Gửi khiếu nại thất bại.'), e);
    }
  }

  // Lấy dữ liệu hội thoại tranh chấp
  Future<DisputeChatData> fetchDisputeChat(String disputeId) async {
    try {
      final response = await _dio.get('/v1/disputes/$disputeId/chat');
      final data = response.data;
      if (data != null && data['data'] is Map<String, dynamic>) {
        return DisputeChatData.fromJson(data['data'] as Map<String, dynamic>);
      }
      return DisputeChatData(
        disputeId: disputeId,
        disputeTitle: 'Tranh chấp',
        disputeStatus: 'OPEN',
      );
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Không thể tải hội thoại tranh chấp.'), e);
    }
  }

  // Gửi tin nhắn trong phiên tranh chấp
  Future<DisputeChatMessageItem> sendDisputeChatMessage(
    String disputeId,
    String messageText, {
    String? attachmentUrl,
  }) async {
    try {
      final payload = {
        'messageText': messageText,
        'targetParty': 'WORKER',
        if (attachmentUrl != null && attachmentUrl.isNotEmpty) 'attachmentUrl': attachmentUrl,
      };
      final response = await _dio.post('/v1/disputes/$disputeId/chat/messages', data: payload);
      final data = response.data;
      if (data != null && data['data'] is Map<String, dynamic>) {
        return DisputeChatMessageItem.fromJson(data['data'] as Map<String, dynamic>);
      }
      return DisputeChatMessageItem(
        id: 'local-${DateTime.now().millisecondsSinceEpoch}',
        conversationId: 'temp',
        senderId: 'me',
        senderName: 'Tôi',
        senderRole: 'WORKER',
        messageText: messageText,
        attachmentUrl: attachmentUrl,
        isMe: true,
        createdAt: DateTime.now(),
      );
    } catch (e) {
      throw RepositoryException(_extractErrorMessage(e, 'Gửi tin nhắn thất bại.'), e);
    }
  }

  // Đánh dấu đã đọc tin nhắn tranh chấp
  Future<void> markDisputeChatRead(String disputeId) async {
    try {
      await _dio.post(
        '/v1/disputes/$disputeId/chat/read',
        queryParameters: {'party': 'WORKER'},
      );
    } catch (_) {
      // Bỏ qua lỗi ngầm khi đánh dấu đọc
    }
  }

  // UC-101: Kháng nghị quyết định Level-1 lên Quản trị viên (BR-54: 7 ngày)
  Future<WorkerDisputeItem> escalateDispute(String disputeId, String reason) async {
    try {
      final response = await _dio.post(
        '/v1/disputes/$disputeId/escalate',
        data: {'reason': reason},
      );
      final data = response.data;
      if (data is Map<String, dynamic> && data['data'] is Map<String, dynamic>) {
        return WorkerDisputeItem.fromJson(data['data'] as Map<String, dynamic>);
      }
      throw const RepositoryException('Không nhận được phản hồi hợp lệ từ máy chủ.');
    } catch (e) {
      if (e is RepositoryException) rethrow;
      throw RepositoryException(_extractErrorMessage(e, 'Gửi kháng nghị thất bại.'), e);
    }
  }

  // UC-98: Bổ sung bằng chứng cho tranh chấp đang mở/điều tra
  Future<WorkerDisputeItem> addDisputeEvidence(
    String disputeId, {
    required String fileType,
    required String fileUrl,
    String? label,
  }) async {
    try {
      final response = await _dio.post(
        '/v1/disputes/$disputeId/evidence',
        data: {
          'fileType': fileType,
          'fileUrl': fileUrl,
          if (label != null && label.trim().isNotEmpty) 'label': label.trim(),
        },
      );
      final data = response.data;
      if (data is Map<String, dynamic> && data['data'] is Map<String, dynamic>) {
        return WorkerDisputeItem.fromJson(data['data'] as Map<String, dynamic>);
      }
      throw const RepositoryException('Không nhận được phản hồi hợp lệ từ máy chủ.');
    } catch (e) {
      if (e is RepositoryException) rethrow;
      throw RepositoryException(_extractErrorMessage(e, 'Nạp bằng chứng thất bại.'), e);
    }
  }
}
