import 'dart:convert';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'package:cani/features/auth/models/user_dto.dart';
import 'package:cani/features/direct_chat/models/direct_chat_models.dart';
import 'package:cani/features/ekyc/models/ekyc_models.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';

final workerSessionCacheProvider = Provider<WorkerSessionCache>((ref) {
  return const WorkerSessionCache();
});

class CachedRadarPrefs {
  const CachedRadarPrefs({
    this.isOnline = false,
    this.searchRadiusKm = 15.0,
    this.preferredLat,
    this.preferredLng,
    this.preferredAddress,
    this.isRadarView = true,
  });

  final bool isOnline;
  final double searchRadiusKm;
  final double? preferredLat;
  final double? preferredLng;
  final String? preferredAddress;
  final bool isRadarView;

  factory CachedRadarPrefs.fromJson(Map<String, dynamic> json) {
    return CachedRadarPrefs(
      isOnline: json['isOnline'] == true,
      searchRadiusKm: (json['searchRadiusKm'] is num && (json['searchRadiusKm'] as num) > 0)
          ? (json['searchRadiusKm'] as num).toDouble()
          : 15.0,
      preferredLat: (json['preferredLat'] is num) ? (json['preferredLat'] as num).toDouble() : null,
      preferredLng: (json['preferredLng'] is num) ? (json['preferredLng'] as num).toDouble() : null,
      preferredAddress: json['preferredAddress']?.toString(),
      isRadarView: json['isRadarView'] != false,
    );
  }

  Map<String, dynamic> toJson() => {
        'isOnline': isOnline,
        'searchRadiusKm': searchRadiusKm,
        if (preferredLat != null) 'preferredLat': preferredLat,
        if (preferredLng != null) 'preferredLng': preferredLng,
        if (preferredAddress != null) 'preferredAddress': preferredAddress,
        'isRadarView': isRadarView,
      };
}

/// Cache cục bộ nhẹ gắn theo `userId` giúp app Worker khôi phục ngay trạng thái
/// lần mở trước (hồ sơ user, kết quả eKYC, cấu hình Radar) trước khi API đồng bộ xong.
class WorkerSessionCache {
  const WorkerSessionCache([this._storage = const FlutterSecureStorage()]);

  static const String cachedUserKey = 'cani_cached_user_v1';
  static String _ekycKey(String userId) => 'cani_cached_ekyc_v1_$userId';
  static String _radarKey(String userId) => 'cani_cached_radar_v1_$userId';
  static String _assignmentsKey(String userId) => 'cani_cached_assignments_v1_$userId';
  static String _proposalsKey(String userId) => 'cani_cached_proposals_v1_$userId';
  static String _conversationsKey(String userId) => 'cani_cached_conversations_v1_$userId';

  static const int _maxCachedAssignments = 40;
  static const int _maxCachedProposals = 25;
  static const int _maxCachedConversations = 30;

  final FlutterSecureStorage _storage;

  Future<UserDto?> readCachedUser() async {
    try {
      final raw = await _storage.read(key: cachedUserKey);
      if (raw == null || raw.isEmpty) return null;
      final decoded = jsonDecode(raw);
      if (decoded is! Map) return null;
      final user = UserDto.fromJson(Map<String, Object?>.from(decoded));
      return user.id.isNotEmpty ? user : null;
    } catch (_) {
      return null;
    }
  }

  Future<void> saveCachedUser(UserDto user) async {
    if (user.id.isEmpty) return;
    try {
      await _storage.write(
        key: cachedUserKey,
        value: jsonEncode(user.toJson()),
      );
    } catch (_) {
      // Bỏ qua nếu thiết bị/test không hỗ trợ storage plugin
    }
  }

  Future<EkycVerificationItem?> readEkycStatus(String userId) async {
    if (userId.trim().isEmpty) return null;
    try {
      final raw = await _storage.read(key: _ekycKey(userId));
      if (raw == null || raw.isEmpty) return null;
      final decoded = jsonDecode(raw);
      if (decoded is! Map) return null;
      return EkycVerificationItem.fromJson(Map<String, dynamic>.from(decoded));
    } catch (_) {
      return null;
    }
  }

  Future<void> saveEkycStatus(String userId, EkycVerificationItem? item) async {
    if (userId.trim().isEmpty) return;
    try {
      if (item == null) {
        await _storage.delete(key: _ekycKey(userId));
      } else {
        await _storage.write(
          key: _ekycKey(userId),
          value: jsonEncode(item.toJson()),
        );
      }
    } catch (_) {}
  }

  Future<CachedRadarPrefs?> readRadarPrefs(String userId) async {
    if (userId.trim().isEmpty) return null;
    try {
      final raw = await _storage.read(key: _radarKey(userId));
      if (raw == null || raw.isEmpty) return null;
      final decoded = jsonDecode(raw);
      if (decoded is! Map) return null;
      return CachedRadarPrefs.fromJson(Map<String, dynamic>.from(decoded));
    } catch (_) {
      return null;
    }
  }

  Future<void> saveRadarPrefs(String userId, CachedRadarPrefs prefs) async {
    if (userId.trim().isEmpty) return;
    try {
      await _storage.write(
        key: _radarKey(userId),
        value: jsonEncode(prefs.toJson()),
      );
    } catch (_) {}
  }

  Future<List<T>?> _readJsonList<T>(
    String key,
    T Function(Map<String, dynamic>) fromJson,
  ) async {
    try {
      final raw = await _storage.read(key: key);
      if (raw == null || raw.isEmpty) return null;
      final decoded = jsonDecode(raw);
      if (decoded is! List) return null;
      return decoded
          .whereType<Map>()
          .map((item) => fromJson(Map<String, dynamic>.from(item)))
          .toList();
    } catch (_) {
      return null;
    }
  }

  Future<void> _saveJsonList<T>(
    String key,
    List<T> items,
    int maxItems,
    Map<String, dynamic> Function(T) toJson,
  ) async {
    try {
      final payload = items.take(maxItems).map(toJson).toList();
      await _storage.write(key: key, value: jsonEncode(payload));
    } catch (_) {}
  }

  Future<List<ShiftAssignmentItem>?> readAssignments(String userId) async {
    if (userId.trim().isEmpty) return null;
    return _readJsonList(_assignmentsKey(userId), ShiftAssignmentItem.fromJson);
  }

  Future<void> saveAssignments(String userId, List<ShiftAssignmentItem> items) async {
    if (userId.trim().isEmpty) return;
    await _saveJsonList(
      _assignmentsKey(userId),
      items,
      _maxCachedAssignments,
      (item) => item.toJson(),
    );
  }

  Future<List<JobProposalItem>?> readProposals(String userId) async {
    if (userId.trim().isEmpty) return null;
    return _readJsonList(_proposalsKey(userId), JobProposalItem.fromJson);
  }

  Future<void> saveProposals(String userId, List<JobProposalItem> items) async {
    if (userId.trim().isEmpty) return;
    await _saveJsonList(
      _proposalsKey(userId),
      items,
      _maxCachedProposals,
      (item) => item.toJson(),
    );
  }

  Future<List<DirectChatConversation>?> readConversations(String userId) async {
    if (userId.trim().isEmpty) return null;
    return _readJsonList(_conversationsKey(userId), DirectChatConversation.fromJson);
  }

  Future<void> saveConversations(
    String userId,
    List<DirectChatConversation> items,
  ) async {
    if (userId.trim().isEmpty) return;
    await _saveJsonList(
      _conversationsKey(userId),
      items,
      _maxCachedConversations,
      (item) => item.toJson(),
    );
  }

  Future<void> clearUserSnapshots(String? userId) async {
    try {
      await Future.wait([
        _storage.delete(key: cachedUserKey),
        if (userId != null && userId.trim().isNotEmpty) ...[
          _storage.delete(key: _ekycKey(userId)),
          _storage.delete(key: _radarKey(userId)),
          _storage.delete(key: _assignmentsKey(userId)),
          _storage.delete(key: _proposalsKey(userId)),
          _storage.delete(key: _conversationsKey(userId)),
        ],
      ]);
    } catch (_) {}
  }
}
