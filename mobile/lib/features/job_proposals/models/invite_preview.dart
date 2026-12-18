class InvitePreview {
  const InvitePreview({
    required this.eventName,
    this.jobType,
    this.venueAddress,
    this.startTime,
    this.endTime,
    this.hourlyWage,
  });

  final String eventName;
  final String? jobType;
  final String? venueAddress;
  final DateTime? startTime;
  final DateTime? endTime;
  final num? hourlyWage;

  factory InvitePreview.fromJson(Map<String, Object?> json) {
    return InvitePreview(
      eventName: (json['eventName'] as String? ?? '').trim(),
      jobType: json['jobType'] as String?,
      venueAddress: json['venueAddress'] as String?,
      startTime: DateTime.tryParse(json['startTime'] as String? ?? '')?.toLocal(),
      endTime: DateTime.tryParse(json['endTime'] as String? ?? '')?.toLocal(),
      hourlyWage: json['hourlyWage'] as num?,
    );
  }
}
