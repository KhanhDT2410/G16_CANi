import 'dart:convert';

class InvitePreview {
  const InvitePreview({
    required this.eventName,
    this.eventDescription,
    this.eventImageUrl,
    this.jobType,
    this.shiftDescription,
    this.shiftImageUrl,
    this.venueAddress,
    this.arrivalTime,
    this.startTime,
    this.endTime,
    this.hourlyWage,
    this.allowance,
    this.dressCode,
    this.customSkillNotes,
    this.checklistItems = const [],
    this.remainingSlots,
    this.expiresAt,
  });

  final String eventName;
  final String? eventDescription;
  final String? eventImageUrl;
  final String? jobType;
  final String? shiftDescription;
  final String? shiftImageUrl;
  final String? venueAddress;
  final DateTime? arrivalTime;
  final DateTime? startTime;
  final DateTime? endTime;
  final num? hourlyWage;
  final num? allowance;
  final String? dressCode;
  final String? customSkillNotes;
  final List<String> checklistItems;
  final int? remainingSlots;
  final DateTime? expiresAt;

  String? get displayImageUrl {
    final shiftImg = shiftImageUrl?.trim();
    if (shiftImg != null && shiftImg.isNotEmpty) return shiftImg;
    final eventImg = eventImageUrl?.trim();
    if (eventImg != null && eventImg.isNotEmpty) return eventImg;
    return null;
  }

  String? get displayDescription {
    final shiftDesc = shiftDescription?.trim();
    if (shiftDesc != null && shiftDesc.isNotEmpty) return shiftDesc;
    final eventDesc = eventDescription?.trim();
    if (eventDesc != null && eventDesc.isNotEmpty) return eventDesc;
    return null;
  }

  num? get estimatedTotalPay {
    final wage = hourlyWage;
    final start = startTime;
    final end = endTime;
    if (wage == null || start == null || end == null) return null;
    final minutes = end.difference(start).inMinutes;
    if (minutes <= 0) return null;
    final base = (wage * minutes) / 60;
    return (base + (allowance ?? 0)).round();
  }

  factory InvitePreview.fromJson(Map<String, Object?> json) {
    return InvitePreview(
      eventName: (json['eventName'] as String? ?? '').trim(),
      eventDescription: json['eventDescription'] as String?,
      eventImageUrl: json['eventImageUrl'] as String?,
      jobType: json['jobType'] as String?,
      shiftDescription: json['shiftDescription'] as String?,
      shiftImageUrl: json['shiftImageUrl'] as String?,
      venueAddress: json['venueAddress'] as String?,
      arrivalTime: DateTime.tryParse(json['arrivalTime'] as String? ?? '')?.toLocal(),
      startTime: DateTime.tryParse(json['startTime'] as String? ?? '')?.toLocal(),
      endTime: DateTime.tryParse(json['endTime'] as String? ?? '')?.toLocal(),
      hourlyWage: json['hourlyWage'] as num?,
      allowance: json['allowance'] as num?,
      dressCode: json['dressCode'] as String?,
      customSkillNotes: json['customSkillNotes'] as String?,
      checklistItems: _parseChecklist(json['checklist']),
      remainingSlots: (json['remainingSlots'] as num?)?.toInt(),
      expiresAt: DateTime.tryParse(json['expiresAt'] as String? ?? '')?.toLocal(),
    );
  }

  static List<String> _parseChecklist(Object? raw) {
    if (raw == null) return const [];
    if (raw is List) {
      return raw
          .map((item) {
            if (item is Map) return (item['title'] ?? '').toString().trim();
            return item.toString().trim();
          })
          .where((e) => e.isNotEmpty)
          .toList();
    }
    final text = raw.toString().trim();
    if (text.isEmpty) return const [];
    if (text.startsWith('[')) {
      try {
        final decoded = jsonDecode(text);
        if (decoded is List) {
          return _parseChecklist(decoded);
        }
      } catch (_) {
        // Fallback line split below
      }
    }
    return text
        .split(RegExp(r'[\r\n]+'))
        .map((line) => line.replaceFirst(RegExp(r'^[-*•\d.)\s]+'), '').trim())
        .where((line) => line.isNotEmpty)
        .toList();
  }
}
