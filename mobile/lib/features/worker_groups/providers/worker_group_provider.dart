import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/features/worker_groups/models/group_proposal_models.dart';
import 'package:cani/features/worker_groups/models/worker_group_models.dart';

class AcceptProposalResult {
  final bool success;
  final int? statusCode;
  final String? message;

  const AcceptProposalResult({
    required this.success,
    this.statusCode,
    this.message,
  });
}

class WorkerGroupsState {
  final List<WorkerGroupModel> myGroups;
  final List<WorkerGroupModel> pendingInvites;
  final List<WorkerGroupMemberModel> currentGroupMembers;
  final List<GroupProposalModel> groupProposals;
  final List<GroupShiftModel> groupShifts;
  final bool isLoading;
  final bool isMemberLoading;
  final bool isProposalLoading;
  final bool isShiftsLoading;
  final String? errorMessage;

  const WorkerGroupsState({
    this.myGroups = const [],
    this.pendingInvites = const [],
    this.currentGroupMembers = const [],
    this.groupProposals = const [],
    this.groupShifts = const [],
    this.isLoading = false,
    this.isMemberLoading = false,
    this.isProposalLoading = false,
    this.isShiftsLoading = false,
    this.errorMessage,
  });

  WorkerGroupsState copyWith({
    List<WorkerGroupModel>? myGroups,
    List<WorkerGroupModel>? pendingInvites,
    List<WorkerGroupMemberModel>? currentGroupMembers,
    List<GroupProposalModel>? groupProposals,
    List<GroupShiftModel>? groupShifts,
    bool? isLoading,
    bool? isMemberLoading,
    bool? isProposalLoading,
    bool? isShiftsLoading,
    String? errorMessage,
  }) {
    return WorkerGroupsState(
      myGroups: myGroups ?? this.myGroups,
      pendingInvites: pendingInvites ?? this.pendingInvites,
      currentGroupMembers: currentGroupMembers ?? this.currentGroupMembers,
      groupProposals: groupProposals ?? this.groupProposals,
      groupShifts: groupShifts ?? this.groupShifts,
      isLoading: isLoading ?? this.isLoading,
      isMemberLoading: isMemberLoading ?? this.isMemberLoading,
      isProposalLoading: isProposalLoading ?? this.isProposalLoading,
      isShiftsLoading: isShiftsLoading ?? this.isShiftsLoading,
      errorMessage: errorMessage,
    );
  }
}

class WorkerGroupsNotifier extends StateNotifier<WorkerGroupsState> {
  WorkerGroupsNotifier(this._ref) : super(const WorkerGroupsState()) {
    loadMyGroups();
    loadMyPendingInvites();
  }

  final Ref _ref;

  Future<void> loadMyPendingInvites() async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.get('/v1/worker-groups/my/invites');

      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final listRaw = body is Map<String, dynamic> && body.containsKey('data')
            ? body['data'] as List<dynamic>?
            : body as List<dynamic>?;

        final invites = (listRaw ?? [])
            .map((e) => WorkerGroupModel.fromJson(e as Map<String, dynamic>))
            .toList();

        state = state.copyWith(pendingInvites: invites);
      }
    } catch (e) {
      debugPrint('Lỗi tải danh sách lời mời vào đội: $e');
    }
  }

  Future<bool> acceptInvite(String groupId) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post('/v1/worker-groups/$groupId/join');

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadMyGroups();
        await loadMyPendingInvites();
        return true;
      }
      return false;
    } catch (e) {
      debugPrint('Lỗi chấp nhận lời mời vào nhóm: $e');
      return false;
    }
  }

  Future<String?> joinGroupByCode(String inviteCode) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups/join-by-code',
        data: {'inviteCode': inviteCode.trim().toUpperCase()},
      );

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadMyGroups();
        return null; // Thành công, không có lỗi
      }
      return 'Không thể gia nhập nhóm. Vui lòng thử lại.';
    } catch (e) {
      debugPrint('Lỗi gia nhập nhóm bằng mã: $e');
      if (e is DioException && e.response?.data != null) {
        final data = e.response!.data;
        if (data is Map && data.containsKey('message')) {
          return data['message'].toString();
        }
      }
      return 'Mã mời không hợp lệ hoặc nhóm đã đủ thành viên';
    }
  }

  Future<void> loadMyGroups() async {
    state = state.copyWith(isLoading: true, errorMessage: null);
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.get('/v1/worker-groups/my');

      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final listRaw = body is Map<String, dynamic> && body.containsKey('data')
            ? body['data'] as List<dynamic>?
            : body as List<dynamic>?;

        final groups = (listRaw ?? [])
            .map((e) => WorkerGroupModel.fromJson(e as Map<String, dynamic>))
            .toList();

        state = state.copyWith(myGroups: groups, isLoading: false);
        return;
      }
      state = state.copyWith(isLoading: false);
    } catch (e) {
      debugPrint('Lỗi tải danh sách đội: $e');
      state = state.copyWith(
        isLoading: false,
        errorMessage: AppErrorFormatter.format(e, fallback: 'Không thể tải danh sách đội.'),
      );
    }
  }

  Future<bool> createGroup(CreateWorkerGroupModel model) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups',
        data: model.toJson(),
      );

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadMyGroups();
        return true;
      }
      return false;
    } catch (e) {
      debugPrint('Lỗi tạo đội mới: $e');
      return false;
    }
  }

  Future<void> loadGroupMembers(String groupId) async {
    state = state.copyWith(isMemberLoading: true, currentGroupMembers: []);
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.get('/v1/worker-groups/$groupId/members');

      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final listRaw = body is Map<String, dynamic> && body.containsKey('data')
            ? body['data'] as List<dynamic>?
            : body as List<dynamic>?;

        final members = (listRaw ?? [])
            .map((e) =>
                WorkerGroupMemberModel.fromJson(e as Map<String, dynamic>))
            .toList();

        state = state.copyWith(
          currentGroupMembers: members,
          isMemberLoading: false,
        );
        return;
      }
      state = state.copyWith(isMemberLoading: false);
    } catch (e) {
      debugPrint('Lỗi tải thành viên đội: $e');
      state = state.copyWith(isMemberLoading: false);
    }
  }

  Future<bool> inviteMember({
    required String groupId,
    required String workerId,
    String? roleTitle,
  }) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups/$groupId/members/invite',
        data: {
          'workerId': workerId,
          if (roleTitle != null && roleTitle.isNotEmpty) 'roleTitle': roleTitle,
        },
      );

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadGroupMembers(groupId);
        await loadMyGroups();
        return true;
      }
      return false;
    } catch (e) {
      debugPrint('Lỗi mời thành viên vào nhóm: $e');
      return false;
    }
  }

  Future<bool> removeMember({
    required String groupId,
    required String workerId,
  }) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.delete(
        '/v1/worker-groups/$groupId/members/$workerId',
      );

      if (response.statusCode == 200 || response.statusCode == 204) {
        await loadGroupMembers(groupId);
        await loadMyGroups();
        return true;
      }
      return false;
    } catch (e) {
      debugPrint('Lỗi xóa hoặc rời nhóm: $e');
      return false;
    }
  }

  /// F4 & F6: Nút ý chí giải tán đội (Leader hoặc Admin).
  Future<({bool success, String? message})> dissolveGroup(String groupId) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post('/v1/worker-groups/$groupId/dissolve');

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadMyGroups();
        return (success: true, message: null);
      }
      return (success: false, message: 'Giải tán đội thất bại');
    } on DioException catch (e) {
      debugPrint('Lỗi giải tán đội: $e');
      String msg = 'Giải tán đội thất bại';
      if (e.response?.data is Map<String, dynamic>) {
        final data = e.response!.data as Map<String, dynamic>;
        msg = data['message'] as String? ?? msg;
      }
      return (success: false, message: msg);
    } catch (e) {
      debugPrint('Lỗi giải tán đội: $e');
      return (success: false, message: AppErrorFormatter.format(e, fallback: 'Giải tán đội thất bại.'));
    }
  }

  /// Task 3: Danh sách đề xuất ca gửi đến đội (chỉ Leader/Admin, API trả 403 với member thường).
  Future<void> loadGroupProposals(String groupId) async {
    state = state.copyWith(isProposalLoading: true);
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio
          .get('/v1/worker-groups/$groupId/group-proposals');

      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final listRaw =
            body is Map<String, dynamic> && body.containsKey('data')
                ? body['data'] as List<dynamic>?
                : body as List<dynamic>?;

        final proposals = (listRaw ?? [])
            .whereType<Map<String, dynamic>>()
            .map((e) => GroupProposalModel.fromJson(e))
            .toList();

        state =
            state.copyWith(groupProposals: proposals, isProposalLoading: false);
        return;
      }
      state = state.copyWith(
        groupProposals: const [],
        isProposalLoading: false,
      );
    } catch (e) {
      // Không phải leader (403) hoặc lỗi mạng: để trống, không phá UI.
      debugPrint('Lỗi tải đề xuất ca cho đội: $e');
      state = state.copyWith(
        groupProposals: const [],
        isProposalLoading: false,
      );
    }
  }

  /// Re-check điều kiện member (kết quả tính mới) trước khi leader accept.
  Future<void> loadEligibleMembers(String groupId, String proposalId) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.get(
        '/v1/worker-groups/$groupId/group-proposals/eligible',
        queryParameters: {'proposalId': proposalId},
      );

      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final dto = body is Map<String, dynamic> && body.containsKey('data')
            ? body['data'] as Map<String, dynamic>?
            : body as Map<String, dynamic>?;

        if (dto != null) {
          final fresh = GroupProposalModel.fromJson(dto);
          state = state.copyWith(
            groupProposals: state.groupProposals
                .map((p) => p.proposalId == proposalId ? fresh : p)
                .toList(),
          );
        }
      }
    } catch (e) {
      debugPrint('Lỗi tải thành viên đủ điều kiện: $e');
    }
  }

  /// Accept trả 409 khi slot vừa bị fill hết / 400 khi member không đủ điều kiện:
  Future<AcceptProposalResult> acceptGroupProposal(
    String groupId,
    String proposalId, [
    List<String> memberWorkerIds = const [],
  ]) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups/$groupId/group-proposals/$proposalId/accept',
        data: memberWorkerIds.isEmpty ? {} : {'memberWorkerIds': memberWorkerIds},
      );

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadGroupProposals(groupId);
        return const AcceptProposalResult(success: true);
      }
      return AcceptProposalResult(success: false, statusCode: response.statusCode);
    } catch (e) {
      debugPrint('Lỗi xác nhận đề xuất ca cho đội: $e');
      if (e is DioException) {
        return AcceptProposalResult(
          success: false,
          statusCode: e.response?.statusCode,
          message: AppErrorFormatter.format(e, fallback: 'Không thể xác nhận đề xuất ca cho đội.'),
        );
      }
      return AcceptProposalResult(
        success: false,
        message: AppErrorFormatter.format(e, fallback: 'Không thể xác nhận đề xuất ca cho đội.'),
      );
    }
  }

  Future<bool> rejectGroupProposal(
    String groupId,
    String proposalId,
    String? reason,
  ) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups/$groupId/group-proposals/$proposalId/reject',
        data: {
          if (reason != null && reason.isNotEmpty) 'reason': reason,
        },
      );

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadGroupProposals(groupId);
        return true;
      }
      return false;
    } catch (e) {
      debugPrint('Lỗi từ chối đề xuất ca cho đội: $e');
      return false;
    }
  }

  /// Task 5: Chuyển giao đội trưởng sang member ACTIVE khác (PENDING proposals bị hết hạn).
  Future<bool> transferLeader(
    String groupId,
    String newLeaderWorkerId,
  ) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups/$groupId/transfer-leader',
        data: {'newLeaderWorkerId': newLeaderWorkerId},
      );

      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadMyGroups();
        return true;
      }
      return false;
    } catch (e) {
      debugPrint('Lỗi chuyển giao đội trưởng: $e');
      return false;
    }
  }

  /// UC-71: Cập nhật thông tin nhóm (chỉ Leader).
  Future<bool> updateGroup(String groupId, Map<String, dynamic> payload) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.put('/v1/worker-groups/$groupId', data: payload);
      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadMyGroups();
        return true;
      }
      return false;
    } catch (e) {
      debugPrint('Lỗi cập nhật nhóm: $e');
      return false;
    }
  }

  /// UC-75: Tải danh sách ca làm việc của đội kèm tiến độ quân số.
  Future<void> loadGroupShifts(String groupId) async {
    state = state.copyWith(isShiftsLoading: true);
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.get('/v1/worker-groups/$groupId/shifts');
      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final listRaw = body is Map<String, dynamic> && body.containsKey('data')
            ? body['data'] as List<dynamic>?
            : body as List<dynamic>?;
        final shifts = (listRaw ?? [])
            .whereType<Map<String, dynamic>>()
            .map(GroupShiftModel.fromJson)
            .toList();
        state = state.copyWith(groupShifts: shifts, isShiftsLoading: false);
        return;
      }
      state = state.copyWith(groupShifts: const [], isShiftsLoading: false);
    } catch (e) {
      debugPrint('Lỗi tải danh sách ca làm của đội: $e');
      state = state.copyWith(groupShifts: const [], isShiftsLoading: false);
    }
  }

  /// In-Group Substitution: Lấy danh sách thành viên dự bị trong đội cho 1 ca.
  Future<List<GroupEligibleMemberModel>> loadSubstituteCandidates(
    String groupId,
    String shiftId,
  ) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.get(
        '/v1/worker-groups/$groupId/shifts/$shiftId/substitute-candidates',
      );
      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final listRaw = body is Map<String, dynamic> && body.containsKey('data')
            ? body['data'] as List<dynamic>?
            : body as List<dynamic>?;
        return (listRaw ?? [])
            .whereType<Map<String, dynamic>>()
            .map(GroupEligibleMemberModel.fromJson)
            .toList();
      }
      return const [];
    } catch (e) {
      debugPrint('Lỗi tải ứng viên thế chỗ nội bộ: $e');
      return const [];
    }
  }

  /// In-Group Substitution: Cử 1 thành viên dự bị thế chỗ atomic 1 slot.
  Future<AcceptProposalResult> substituteMember(
    String groupId,
    String shiftId,
    String replacementWorkerId,
  ) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups/$groupId/shifts/$shiftId/substitute',
        data: {'replacementWorkerId': replacementWorkerId},
      );
      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadGroupShifts(groupId);
        return const AcceptProposalResult(success: true);
      }
      return AcceptProposalResult(success: false, statusCode: response.statusCode);
    } catch (e) {
      debugPrint('Lỗi cử người thế chỗ: $e');
      return AcceptProposalResult(
        success: false,
        statusCode: e is DioException ? e.response?.statusCode : null,
        message: AppErrorFormatter.format(e, fallback: 'Không thể cử thành viên thế chỗ.'),
      );
    }
  }

  /// Group Emergency Direct Apply: Xem trước thành viên đủ điều kiện cho ca khẩn cấp.
  Future<GroupProposalModel?> previewEmergencyApply(
    String groupId,
    String shiftId,
  ) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.get(
        '/v1/worker-groups/$groupId/emergency-apply/$shiftId/preview',
      );
      if (response.statusCode == 200 && response.data != null) {
        final body = response.data;
        final dto = body is Map<String, dynamic> && body.containsKey('data')
            ? body['data'] as Map<String, dynamic>?
            : body as Map<String, dynamic>?;
        if (dto != null) {
          return GroupProposalModel.fromJson(dto);
        }
      }
      return null;
    } catch (e) {
      debugPrint('Lỗi xem trước ứng tuyển ca khẩn cấp bằng đội: $e');
      return null;
    }
  }

  /// Group Emergency Direct Apply: Nhận thẳng ca khẩn cấp trên Radar bằng đội hình k người.
  Future<AcceptProposalResult> emergencyApplyForGroup(
    String groupId,
    String shiftId, [
    List<String> memberWorkerIds = const [],
  ]) async {
    try {
      final dio = _ref.read(dioProvider);
      final response = await dio.post(
        '/v1/worker-groups/$groupId/emergency-apply/$shiftId',
        data: memberWorkerIds.isEmpty ? {} : {'memberWorkerIds': memberWorkerIds},
      );
      if (response.statusCode == 200 || response.statusCode == 201) {
        await loadGroupShifts(groupId);
        return const AcceptProposalResult(success: true);
      }
      return AcceptProposalResult(success: false, statusCode: response.statusCode);
    } catch (e) {
      debugPrint('Lỗi ứng tuyển ca khẩn cấp bằng đội: $e');
      return AcceptProposalResult(
        success: false,
        statusCode: e is DioException ? e.response?.statusCode : null,
        message: AppErrorFormatter.format(e, fallback: 'Không thể nhận ca khẩn cấp bằng đội.'),
      );
    }
  }
}

final workerGroupsProvider =
    StateNotifierProvider<WorkerGroupsNotifier, WorkerGroupsState>((ref) {
  return WorkerGroupsNotifier(ref);
});
