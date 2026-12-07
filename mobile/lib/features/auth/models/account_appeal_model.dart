class AccountLockInfoModel {
  const AccountLockInfoModel({
    required this.found,
    required this.isLocked,
    required this.status,
    required this.lockReason,
  });

  final bool found;
  final bool isLocked;
  final String status;
  final String lockReason;

  factory AccountLockInfoModel.fromJson(Map<String, Object?> json) {
    return AccountLockInfoModel(
      found: json['found'] == true,
      isLocked: json['isLocked'] == true,
      status: json['status']?.toString() ?? 'ACTIVE',
      lockReason: json['lockReason']?.toString() ?? '',
    );
  }
}

class AccountAppealModel {
  const AccountAppealModel({
    required this.id,
    required this.email,
    required this.reasonCategory,
    required this.appealContent,
    required this.status,
    this.adminNotes,
  });

  final String id;
  final String email;
  final String reasonCategory;
  final String appealContent;
  final String status;
  final String? adminNotes;

  factory AccountAppealModel.fromJson(Map<String, Object?> json) {
    return AccountAppealModel(
      id: json['id']?.toString() ?? '',
      email: json['email']?.toString() ?? '',
      reasonCategory: json['reasonCategory']?.toString() ?? '',
      appealContent: json['appealContent']?.toString() ?? '',
      status: json['status']?.toString() ?? 'SUBMITTED',
      adminNotes: json['adminNotes']?.toString(),
    );
  }
}
