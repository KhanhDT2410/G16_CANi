import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/features/worker_groups/data/worker_group_repository.dart';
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
  final String? memberErrorMessage;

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
    this.memberErrorMessage,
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
    String? memberErrorMessage,
    bool clearMemberError = false,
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
      memberErrorMessage:
          clearMemberError ? null : (memberErrorMessage ?? this.memberErrorMessage),
    );
  }
}

class WorkerGroupsNotifier extends StateNotifier<WorkerGroupsState> {
  WorkerGroupsNotifier(this._repository) : super(const WorkerGroupsState()) {
    loadMyGroups();
  }

  final WorkerGroupRepository _repository;

  String _extractErrorMessage(Object error, String fallback) {
    if (error is DioException && error.response?.data is Map<String, dynamic>) {
      final data = error.response!.data as Map<String, dynamic>;
      final msg = data['message']?.toString();
      if (msg != null && msg.trim().isNotEmpty) return msg;
    }
    return AppErrorFormatter.format(error, fallback: fallback);
  }

  Future<void> loadMyPendingInvites() async {
    try {
      final invites = await _repository.fetchMyPendingInvites();
      state = state.copyWith(pendingInvites: invites);
    } catch (e) {
      debugPrint('Lỗi tải danh sách lời mời vào đội: $e');
    }
  }

  Future<bool> acceptInvite(String groupId) async {
    try {
      await _repository.acceptInvite(groupId);
      await loadMyGroups();
      await loadMyPendingInvites();
      return true;
    } catch (e) {
      debugPrint('Lỗi chấp nhận lời mời vào nhóm: $e');
      return false;
    }
  }

  Future<String?> joinGroupByCode(String inviteCode) async {
    try {
      await _repository.joinGroupByCode(inviteCode);
      await loadMyGroups();
      return null;
    } catch (e) {
      debugPrint('Lỗi gia nhập nhóm bằng mã: $e');
      return _extractErrorMessage(
        e,
        'Mã mời không hợp lệ hoặc nhóm đã đủ thành viên',
      );
    }
  }

  Future<void> loadMyGroups() async {
    state = state.copyWith(isLoading: true, errorMessage: null);
    try {
      final groups = await _repository.fetchMyGroups();
      state = state.copyWith(myGroups: groups, isLoading: false);
    } catch (e) {
      debugPrint('Lỗi tải danh sách đội: $e');
      state = state.copyWith(
        isLoading: false,
        errorMessage: AppErrorFormatter.format(
          e,
          fallback: 'Không thể tải danh sách đội.',
        ),
      );
    }
  }

  Future<({bool success, String? message})> createGroup(
    CreateWorkerGroupModel model,
  ) async {
    try {
      await _repository.createGroup(model);
      await loadMyGroups();
      return (success: true, message: null);
    } catch (e) {
      debugPrint('Lỗi tạo đội mới: $e');
      return (
        success: false,
        message: _extractErrorMessage(
          e,
          'Lập đội thất bại. Vui lòng kiểm tra lại thông tin!',
        ),
      );
    }
  }

  /// UC-71: Cập nhật thông tin nhóm (chỉ Leader).
  Future<({bool success, String? message})> updateGroup(
    String groupId,
    Map<String, dynamic> payload,
  ) async {
    try {
      await _repository.updateGroup(groupId, payload);
      await loadMyGroups();
      return (success: true, message: null);
    } catch (e) {
      debugPrint('Lỗi cập nhật nhóm: $e');
      return (
        success: false,
        message: _extractErrorMessage(
          e,
          'Cập nhật thông tin đội thất bại. Vui lòng thử lại!',
        ),
      );
    }
  }

  Future<void> loadGroupMembers(String groupId) async {
    state = state.copyWith(
      isMemberLoading: true,
      currentGroupMembers: const [],
      clearMemberError: true,
    );
    try {
      final members = await _repository.fetchGroupMembers(groupId);
      state = state.copyWith(
        currentGroupMembers: members,
        isMemberLoading: false,
        clearMemberError: true,
      );
    } catch (e) {
      debugPrint('Lỗi tải thành viên đội: $e');
      state = state.copyWith(
        isMemberLoading: false,
        memberErrorMessage: _extractErrorMessage(
          e,
          'Không thể tải danh sách thành viên. Vui lòng thử lại.',
        ),
      );
    }
  }

  Future<({bool success, String? message})> inviteMember({
    required String groupId,
    required String workerId,
    String? roleTitle,
  }) async {
    try {
      await _repository.inviteMember(
        groupId: groupId,
        workerId: workerId,
        roleTitle: roleTitle,
      );
      await loadGroupMembers(groupId);
      await loadMyGroups();
      return (success: true, message: null);
    } catch (e) {
      debugPrint('Lỗi mời thành viên vào nhóm: $e');
      return (
        success: false,
        message: _extractErrorMessage(
          e,
          'Mời thành viên thất bại. Vui lòng kiểm tra lại mã nhân sự!',
        ),
      );
    }
  }

  Future<({bool success, String? message})> removeMember({
    required String groupId,
    required String workerId,
  }) async {
    try {
      await _repository.removeMember(groupId: groupId, workerId: workerId);
      await loadGroupMembers(groupId);
      await loadMyGroups();
      return (success: true, message: null);
    } catch (e) {
      debugPrint('Lỗi xóa hoặc rời nhóm: $e');
      return (
        success: false,
        message: _extractErrorMessage(e, 'Thao tác thất bại. Vui lòng thử lại!'),
      );
    }
  }

  /// F4 & F6: Nút ý chí giải tán đội (Leader hoặc Admin).
  Future<({bool success, String? message})> dissolveGroup(String groupId) async {
    try {
      await _repository.dissolveGroup(groupId);
      state = state.copyWith(
        currentGroupMembers: const [],
        groupProposals: const [],
        groupShifts: const [],
      );
      await loadMyGroups();
      return (success: true, message: null);
    } catch (e) {
      debugPrint('Lỗi giải tán đội: $e');
      return (
        success: false,
        message: _extractErrorMessage(e, 'Giải tán đội thất bại.'),
      );
    }
  }

  /// Task 3: Danh sách đề xuất ca gửi đến đội (chỉ Leader/Admin).
  Future<void> loadGroupProposals(String groupId) async {
    state = state.copyWith(isProposalLoading: true);
    try {
      final proposals = await _repository.fetchGroupProposals(groupId);
      state = state.copyWith(
        groupProposals: proposals,
        isProposalLoading: false,
      );
    } catch (e) {
      debugPrint('Lỗi tải đề xuất ca cho đội: $e');
      state = state.copyWith(
        groupProposals: const [],
        isProposalLoading: false,
      );
    }
  }

  Future<void> loadEligibleMembers(String groupId, String proposalId) async {
    try {
      final fresh = await _repository.fetchEligibleMembers(groupId, proposalId);
      if (fresh != null) {
        state = state.copyWith(
          groupProposals: state.groupProposals
              .map((p) => p.proposalId == proposalId ? fresh : p)
              .toList(),
        );
      }
    } catch (e) {
      debugPrint('Lỗi tải thành viên đủ điều kiện: $e');
    }
  }

  Future<AcceptProposalResult> acceptGroupProposal(
    String groupId,
    String proposalId, [
    List<String> memberWorkerIds = const [],
  ]) async {
    try {
      await _repository.acceptGroupProposal(groupId, proposalId, memberWorkerIds);
      await loadGroupProposals(groupId);
      return const AcceptProposalResult(success: true);
    } catch (e) {
      debugPrint('Lỗi xác nhận đề xuất ca cho đội: $e');
      return AcceptProposalResult(
        success: false,
        statusCode: e is DioException ? e.response?.statusCode : null,
        message: _extractErrorMessage(
          e,
          'Không thể xác nhận đề xuất ca cho đội.',
        ),
      );
    }
  }

  Future<bool> rejectGroupProposal(
    String groupId,
    String proposalId,
    String? reason,
  ) async {
    try {
      await _repository.rejectGroupProposal(groupId, proposalId, reason);
      await loadGroupProposals(groupId);
      return true;
    } catch (e) {
      debugPrint('Lỗi từ chối đề xuất ca cho đội: $e');
      return false;
    }
  }

  /// Task 5: Chuyển giao đội trưởng sang member ACTIVE khác.
  Future<({bool success, String? message})> transferLeader(
    String groupId,
    String newLeaderWorkerId,
  ) async {
    try {
      await _repository.transferLeader(groupId, newLeaderWorkerId);
      await loadMyGroups();
      return (success: true, message: null);
    } catch (e) {
      debugPrint('Lỗi chuyển giao đội trưởng: $e');
      return (
        success: false,
        message: _extractErrorMessage(
          e,
          'Chuyển giao thất bại. Vui lòng thử lại!',
        ),
      );
    }
  }

  /// UC-75: Tải danh sách ca làm việc của đội kèm tiến độ quân số.
  Future<void> loadGroupShifts(String groupId) async {
    state = state.copyWith(isShiftsLoading: true);
    try {
      final shifts = await _repository.fetchGroupShifts(groupId);
      state = state.copyWith(groupShifts: shifts, isShiftsLoading: false);
    } catch (e) {
      debugPrint('Lỗi tải danh sách ca làm của đội: $e');
      state = state.copyWith(groupShifts: const [], isShiftsLoading: false);
    }
  }

  Future<List<GroupEligibleMemberModel>> loadSubstituteCandidates(
    String groupId,
    String shiftId,
  ) async {
    try {
      return await _repository.fetchSubstituteCandidates(groupId, shiftId);
    } catch (e) {
      debugPrint('Lỗi tải ứng viên thế chỗ nội bộ: $e');
      return const [];
    }
  }

  Future<AcceptProposalResult> substituteMember(
    String groupId,
    String shiftId,
    String replacementWorkerId,
  ) async {
    try {
      await _repository.substituteMember(groupId, shiftId, replacementWorkerId);
      await loadGroupShifts(groupId);
      return const AcceptProposalResult(success: true);
    } catch (e) {
      debugPrint('Lỗi cử người thế chỗ: $e');
      return AcceptProposalResult(
        success: false,
        statusCode: e is DioException ? e.response?.statusCode : null,
        message: _extractErrorMessage(e, 'Không thể cử thành viên thế chỗ.'),
      );
    }
  }

  Future<GroupProposalModel?> previewEmergencyApply(
    String groupId,
    String shiftId,
  ) async {
    try {
      return await _repository.previewEmergencyApply(groupId, shiftId);
    } catch (e) {
      debugPrint('Lỗi xem trước ứng tuyển ca khẩn cấp bằng đội: $e');
      return null;
    }
  }

  Future<AcceptProposalResult> emergencyApplyForGroup(
    String groupId,
    String shiftId, [
    List<String> memberWorkerIds = const [],
  ]) async {
    try {
      await _repository.emergencyApplyForGroup(groupId, shiftId, memberWorkerIds);
      await loadGroupShifts(groupId);
      return const AcceptProposalResult(success: true);
    } catch (e) {
      debugPrint('Lỗi ứng tuyển ca khẩn cấp bằng đội: $e');
      return AcceptProposalResult(
        success: false,
        statusCode: e is DioException ? e.response?.statusCode : null,
        message: _extractErrorMessage(
          e,
          'Không thể nhận ca khẩn cấp bằng đội.',
        ),
      );
    }
  }
}

final workerGroupsProvider =
    StateNotifierProvider<WorkerGroupsNotifier, WorkerGroupsState>((ref) {
  return WorkerGroupsNotifier(ref.watch(workerGroupRepositoryProvider));
});
