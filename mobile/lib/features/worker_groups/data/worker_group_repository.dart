import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/features/worker_groups/models/group_proposal_models.dart';
import 'package:cani/features/worker_groups/models/worker_group_models.dart';

class WorkerGroupRepository {
  final Dio _dio;

  const WorkerGroupRepository(this._dio);

  List<dynamic> _extractList(dynamic body) {
    if (body is Map<String, dynamic> && body['data'] is List<dynamic>) {
      return body['data'] as List<dynamic>;
    }
    if (body is List<dynamic>) {
      return body;
    }
    return const [];
  }

  Map<String, dynamic>? _extractMap(dynamic body) {
    if (body is Map<String, dynamic> && body['data'] is Map<String, dynamic>) {
      return body['data'] as Map<String, dynamic>;
    }
    if (body is Map<String, dynamic>) {
      return body;
    }
    return null;
  }

  Future<List<WorkerGroupModel>> fetchMyGroups() async {
    final response = await _dio.get('/v1/worker-groups/my');
    return _extractList(response.data)
        .whereType<Map<String, dynamic>>()
        .map(WorkerGroupModel.fromJson)
        .where((g) => g.isActive)
        .toList();
  }

  Future<List<WorkerGroupModel>> fetchMyPendingInvites() async {
    final response = await _dio.get('/v1/worker-groups/my/invites');
    return _extractList(response.data)
        .whereType<Map<String, dynamic>>()
        .map(WorkerGroupModel.fromJson)
        .where((g) => g.isActive)
        .toList();
  }

  Future<void> acceptInvite(String groupId) async {
    await _dio.post('/v1/worker-groups/$groupId/join');
  }

  Future<void> joinGroupByCode(String inviteCode) async {
    await _dio.post(
      '/v1/worker-groups/join-by-code',
      data: {'inviteCode': inviteCode.trim().toUpperCase()},
    );
  }

  Future<void> createGroup(CreateWorkerGroupModel model) async {
    await _dio.post('/v1/worker-groups', data: model.toJson());
  }

  Future<void> updateGroup(String groupId, Map<String, dynamic> payload) async {
    await _dio.put('/v1/worker-groups/$groupId', data: payload);
  }

  Future<List<WorkerGroupMemberModel>> fetchGroupMembers(String groupId) async {
    final response = await _dio.get('/v1/worker-groups/$groupId/members');
    return _extractList(response.data)
        .whereType<Map<String, dynamic>>()
        .map(WorkerGroupMemberModel.fromJson)
        .where((m) => m.status.toUpperCase() != 'REMOVED')
        .toList();
  }

  Future<void> inviteMember({
    required String groupId,
    required String workerId,
    String? roleTitle,
  }) async {
    await _dio.post(
      '/v1/worker-groups/$groupId/members/invite',
      data: {
        'workerId': workerId,
        if (roleTitle != null && roleTitle.isNotEmpty) 'roleTitle': roleTitle,
      },
    );
  }

  Future<void> removeMember({
    required String groupId,
    required String workerId,
  }) async {
    await _dio.delete('/v1/worker-groups/$groupId/members/$workerId');
  }

  Future<void> dissolveGroup(String groupId) async {
    await _dio.post('/v1/worker-groups/$groupId/dissolve');
  }

  Future<void> transferLeader(String groupId, String newLeaderWorkerId) async {
    await _dio.post(
      '/v1/worker-groups/$groupId/transfer-leader',
      data: {'newLeaderWorkerId': newLeaderWorkerId},
    );
  }

  Future<List<GroupProposalModel>> fetchGroupProposals(String groupId) async {
    final response = await _dio.get('/v1/worker-groups/$groupId/group-proposals');
    return _extractList(response.data)
        .whereType<Map<String, dynamic>>()
        .map(GroupProposalModel.fromJson)
        .toList();
  }

  Future<GroupProposalModel?> fetchEligibleMembers(
    String groupId,
    String proposalId,
  ) async {
    final response = await _dio.get(
      '/v1/worker-groups/$groupId/group-proposals/eligible',
      queryParameters: {'proposalId': proposalId},
    );
    final dto = _extractMap(response.data);
    return dto != null ? GroupProposalModel.fromJson(dto) : null;
  }

  Future<void> acceptGroupProposal(
    String groupId,
    String proposalId,
    List<String> memberWorkerIds,
  ) async {
    await _dio.post(
      '/v1/worker-groups/$groupId/group-proposals/$proposalId/accept',
      data: memberWorkerIds.isEmpty ? {} : {'memberWorkerIds': memberWorkerIds},
    );
  }

  Future<void> rejectGroupProposal(
    String groupId,
    String proposalId,
    String? reason,
  ) async {
    await _dio.post(
      '/v1/worker-groups/$groupId/group-proposals/$proposalId/reject',
      data: {
        if (reason != null && reason.isNotEmpty) 'reason': reason,
      },
    );
  }

  Future<List<GroupShiftModel>> fetchGroupShifts(String groupId) async {
    final response = await _dio.get('/v1/worker-groups/$groupId/shifts');
    return _extractList(response.data)
        .whereType<Map<String, dynamic>>()
        .map(GroupShiftModel.fromJson)
        .toList();
  }

  Future<List<GroupEligibleMemberModel>> fetchSubstituteCandidates(
    String groupId,
    String shiftId,
  ) async {
    final response = await _dio.get(
      '/v1/worker-groups/$groupId/shifts/$shiftId/substitute-candidates',
    );
    return _extractList(response.data)
        .whereType<Map<String, dynamic>>()
        .map(GroupEligibleMemberModel.fromJson)
        .toList();
  }

  Future<void> substituteMember(
    String groupId,
    String shiftId,
    String replacementWorkerId,
  ) async {
    await _dio.post(
      '/v1/worker-groups/$groupId/shifts/$shiftId/substitute',
      data: {'replacementWorkerId': replacementWorkerId},
    );
  }

  Future<GroupProposalModel?> previewEmergencyApply(
    String groupId,
    String shiftId,
  ) async {
    final response = await _dio.get(
      '/v1/worker-groups/$groupId/emergency-apply/$shiftId/preview',
    );
    final dto = _extractMap(response.data);
    return dto != null ? GroupProposalModel.fromJson(dto) : null;
  }

  Future<void> emergencyApplyForGroup(
    String groupId,
    String shiftId,
    List<String> memberWorkerIds,
  ) async {
    await _dio.post(
      '/v1/worker-groups/$groupId/emergency-apply/$shiftId',
      data: memberWorkerIds.isEmpty ? {} : {'memberWorkerIds': memberWorkerIds},
    );
  }
}

final workerGroupRepositoryProvider = Provider<WorkerGroupRepository>((ref) {
  return WorkerGroupRepository(ref.watch(dioProvider));
});
