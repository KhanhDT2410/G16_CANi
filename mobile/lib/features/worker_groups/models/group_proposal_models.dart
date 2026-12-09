import 'package:flutter/foundation.dart';

@immutable
class GroupEligibleMemberModel {
  final String workerId;
  final String fullName;
  final bool isLeader;
  final bool eligible;
  final String? reasonCode;
  final String? reasonMessage;
  final double? distanceKm;
  final List<String> warningCodes;
  final List<String> warningMessages;

  const GroupEligibleMemberModel({
    required this.workerId,
    required this.fullName,
    this.isLeader = false,
    required this.eligible,
    this.reasonCode,
    this.reasonMessage,
    this.distanceKm,
    this.warningCodes = const [],
    this.warningMessages = const [],
  });

  bool get hasWarnings => warningCodes.isNotEmpty;

  factory GroupEligibleMemberModel.fromJson(Map<String, dynamic> json) {
    return GroupEligibleMemberModel(
      workerId: json['workerId']?.toString() ?? '',
      fullName: json['fullName']?.toString() ?? 'Thành viên',
      isLeader: json['isLeader'] as bool? ?? false,
      eligible: json['eligible'] as bool? ?? false,
      reasonCode: json['reasonCode']?.toString(),
      reasonMessage: json['reasonMessage']?.toString(),
      distanceKm: (json['distanceKm'] as num?)?.toDouble(),
      warningCodes: (json['warningCodes'] as List<dynamic>?)
              ?.map((e) => e.toString())
              .toList() ??
          const [],
      warningMessages: (json['warningMessages'] as List<dynamic>?)
              ?.map((e) => e.toString())
              .toList() ??
          const [],
    );
  }
}

@immutable
class GroupProposalModel {
  final String proposalId;
  final String? groupId;
  final String? shiftId;
  final String? eventName;
  final String? jobType;
  final DateTime? startTime;
  final DateTime? endTime;
  final double? hourlyWage;
  final int? requiredWorkers;
  final int? remainingWorkers;
  final bool emergency;
  final double? emergencyBonus;
  final String status;
  final double? matchScore;
  final DateTime? expiresAt;
  final int minPackSize;
  final int? maxClaimableSlots;
  final int? claimableSlots;
  final int? eligibleCount;
  final List<GroupEligibleMemberModel> eligibleMembers;
  final String? source;

  const GroupProposalModel({
    required this.proposalId,
    this.groupId,
    this.shiftId,
    this.eventName,
    this.jobType,
    this.startTime,
    this.endTime,
    this.hourlyWage,
    this.requiredWorkers,
    this.remainingWorkers,
    this.emergency = false,
    this.emergencyBonus,
    this.status = 'PENDING',
    this.matchScore,
    this.expiresAt,
    this.minPackSize = 2,
    this.maxClaimableSlots,
    this.claimableSlots,
    this.eligibleCount,
    this.eligibleMembers = const [],
    this.source,
  });

  int get effectiveMaxSlots =>
      maxClaimableSlots ?? claimableSlots ?? eligibleMembers.where((m) => m.eligible).length;

  factory GroupProposalModel.fromJson(Map<String, dynamic> json) {
    final membersRaw = (json['eligibleMembers'] as List<dynamic>?) ?? [];
    return GroupProposalModel(
      proposalId: json['proposalId']?.toString() ?? '',
      groupId: json['groupId']?.toString(),
      shiftId: json['shiftId']?.toString(),
      eventName: json['eventName']?.toString(),
      jobType: json['jobType']?.toString(),
      startTime: json['startTime'] != null
          ? DateTime.tryParse(json['startTime'].toString())?.toLocal()
          : null,
      endTime: json['endTime'] != null
          ? DateTime.tryParse(json['endTime'].toString())?.toLocal()
          : null,
      hourlyWage: (json['hourlyWage'] as num?)?.toDouble(),
      requiredWorkers: (json['requiredWorkers'] as num?)?.toInt(),
      remainingWorkers: (json['remainingWorkers'] as num?)?.toInt(),
      emergency: json['emergency'] as bool? ?? false,
      emergencyBonus: (json['emergencyBonus'] as num?)?.toDouble(),
      status: json['status']?.toString() ?? 'PENDING',
      matchScore: (json['matchScore'] as num?)?.toDouble(),
      expiresAt: json['expiresAt'] != null
          ? DateTime.tryParse(json['expiresAt'].toString())?.toLocal()
          : null,
      minPackSize: (json['minPackSize'] as num?)?.toInt() ?? 2,
      maxClaimableSlots: (json['maxClaimableSlots'] as num?)?.toInt(),
      claimableSlots: (json['claimableSlots'] as num?)?.toInt(),
      eligibleCount: (json['eligibleCount'] as num?)?.toInt(),
      eligibleMembers: membersRaw
          .whereType<Map<String, dynamic>>()
          .map(GroupEligibleMemberModel.fromJson)
          .toList(),
      source: json['source']?.toString(),
    );
  }
}

@immutable
class GroupShiftMemberModel {
  final String workerId;
  final String fullName;
  final String? phone;
  final bool isGroupLeader;
  final String assignmentStatus;

  const GroupShiftMemberModel({
    required this.workerId,
    required this.fullName,
    this.phone,
    this.isGroupLeader = false,
    required this.assignmentStatus,
  });

  factory GroupShiftMemberModel.fromJson(Map<String, dynamic> json) {
    return GroupShiftMemberModel(
      workerId: json['workerId']?.toString() ?? '',
      fullName: json['fullName']?.toString() ?? 'Thành viên',
      phone: json['phone']?.toString(),
      isGroupLeader: json['isGroupLeader'] as bool? ?? false,
      assignmentStatus: json['assignmentStatus']?.toString() ?? 'CONFIRMED',
    );
  }
}

@immutable
class GroupShiftModel {
  final String shiftId;
  final String jobType;
  final String eventName;
  final String? venueAddress;
  final DateTime? startTime;
  final DateTime? endTime;
  final double? hourlyWage;
  final int totalGroupMembers;
  final int confirmedCount;
  final int checkedInCount;
  final int completedCount;
  final int cancelledCount;
  final List<GroupShiftMemberModel> members;

  const GroupShiftModel({
    required this.shiftId,
    required this.jobType,
    required this.eventName,
    this.venueAddress,
    this.startTime,
    this.endTime,
    this.hourlyWage,
    this.totalGroupMembers = 0,
    this.confirmedCount = 0,
    this.checkedInCount = 0,
    this.completedCount = 0,
    this.cancelledCount = 0,
    this.members = const [],
  });

  bool get hasVacancyFromCancellation => cancelledCount > 0;

  factory GroupShiftModel.fromJson(Map<String, dynamic> json) {
    final membersRaw = (json['members'] as List<dynamic>?) ?? [];
    return GroupShiftModel(
      shiftId: json['shiftId']?.toString() ?? '',
      jobType: json['jobType']?.toString() ?? 'Ca làm việc',
      eventName: json['eventName']?.toString() ?? 'Sự kiện',
      venueAddress: json['venueAddress']?.toString(),
      startTime: json['startTime'] != null
          ? DateTime.tryParse(json['startTime'].toString())?.toLocal()
          : null,
      endTime: json['endTime'] != null
          ? DateTime.tryParse(json['endTime'].toString())?.toLocal()
          : null,
      hourlyWage: (json['hourlyWage'] as num?)?.toDouble(),
      totalGroupMembers: (json['totalGroupMembers'] as num?)?.toInt() ?? 0,
      confirmedCount: (json['confirmedCount'] as num?)?.toInt() ?? 0,
      checkedInCount: (json['checkedInCount'] as num?)?.toInt() ?? 0,
      completedCount: (json['completedCount'] as num?)?.toInt() ?? 0,
      cancelledCount: (json['cancelledCount'] as num?)?.toInt() ?? 0,
      members: membersRaw
          .whereType<Map<String, dynamic>>()
          .map(GroupShiftMemberModel.fromJson)
          .toList(),
    );
  }
}

/// Map mã lý do (SSOT WorkerShiftEligibilityService) về nhãn tiếng Việt.
String groupEligibilityReasonLabel(String? reasonCode) {
  switch (reasonCode) {
    case 'KYC_UNAPPROVED':
    case 'EKYC_REQUIRED':
      return 'Chưa xác thực danh tính (eKYC)';
    case 'USER_INACTIVE':
      return 'Tài khoản đang bị vô hiệu';
    case 'BLOCKED':
      return 'Có hạn chế tương tác với Ban tổ chức';
    case 'LOW_RELIABILITY':
    case 'INSUFFICIENT_RELIABILITY':
      return 'Điểm uy tín không đạt yêu cầu';
    case 'LOW_EXPERIENCE':
      return 'Thiếu kinh nghiệm ca tương đương';
    case 'MISSING_SKILLS':
    case 'MISSING_REQUIRED_SKILL':
      return 'Thiếu kỹ năng bắt buộc';
    case 'INSUFFICIENT_VERIFICATION_TIER':
      return 'Mức xác minh kỹ năng chưa đạt yêu cầu';
    case 'CERTIFICATE_REQUIRED_OR_EXPIRED':
      return 'Thiếu hoặc hết hạn chứng chỉ an toàn bắt buộc';
    case 'SHIFT_CONFLICT':
    case 'SCHEDULE_CONFLICT':
      return 'Đã trùng lịch ca khác';
    case 'RECENT_NO_SHOW':
    case 'RECENT_NO_SHOW_RESTRICTION':
      return 'Đang bị hạn chế do vi phạm vắng mặt gần đây';
    case 'LOCATION_MISSING':
      return 'Chưa cập nhật vị trí GPS hợp lệ';
    case 'OUT_OF_RANGE':
      return 'Vượt quá bán kính tối đa của ca';
    case 'WAGE_BELOW_MIN':
    case 'MIN_WAGE_WARNING':
      return 'Lương ca dưới mức mong muốn cá nhân';
    case 'UNAVAILABLE':
    case 'AVAILABILITY_WARNING':
      return 'Ngoài khung lịch rảnh tuần cố định';
    case 'DISTANCE_PREFERENCE_WARNING':
      return 'Vượt bán kính ưu tiên cá nhân';
    default:
      return 'Chưa đủ điều kiện';
  }
}

/// 'HH:mm' kiểu các card ca hiện có (padLeft 2).
String formatHm(DateTime? dt) => dt == null
    ? '—'
    : '${dt.hour.toString().padLeft(2, '0')}:${dt.minute.toString().padLeft(2, '0')}';

/// Số lương theo kiểu _formatNumber của job_preferences_card (1.200.000).
String formatWage(num? value) {
  if (value == null) return '—';
  return value.round().toString().replaceAllMapped(
        RegExp(r'(\d{1,3})(?=(\d{3})+(?!\d))'),
        (m) => '${m[1]}.',
      );
}
