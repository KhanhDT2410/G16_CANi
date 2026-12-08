import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';

const String kPrivateEvidencePrefix = 'priv:evidence/';

final signedMediaServiceProvider = Provider<SignedMediaService>((ref) {
  final dio = ref.watch(dioProvider);
  return SignedMediaService(dio);
});

class _CachedSignedUrl {
  const _CachedSignedUrl(this.url, this.expiresAt);
  final String url;
  final DateTime expiresAt;
}

/// Service lấy và cache ngắn hạn Pre-Signed URL cho ảnh minh chứng riêng tư (priv:evidence/...).
class SignedMediaService {
  SignedMediaService(this._dio);

  final Dio _dio;
  final Map<String, _CachedSignedUrl> _cache = <String, _CachedSignedUrl>{};
  final Map<String, Future<String>> _inflight = <String, Future<String>>{};

  static bool isPrivateRef(String rawPath) =>
      rawPath.trim().startsWith(kPrivateEvidencePrefix);

  String? getCached(String rawRef) {
    final key = rawRef.trim();
    final entry = _cache[key];
    if (entry == null) return null;
    if (DateTime.now().isAfter(entry.expiresAt)) {
      _cache.remove(key);
      return null;
    }
    return entry.url;
  }

  Future<String> getSignedUrl(String rawRef) async {
    final key = rawRef.trim();
    if (!isPrivateRef(key)) return key;

    final cached = getCached(key);
    if (cached != null) return cached;

    final existing = _inflight[key];
    if (existing != null) return existing;

    final future = _fetchSignedUrl(key);
    _inflight[key] = future;
    try {
      return await future;
    } finally {
      _inflight.remove(key);
    }
  }

  Future<String> _fetchSignedUrl(String ref) async {
    final response = await _dio.get<Map<String, Object?>>(
      '/v1/media/signed-url',
      queryParameters: <String, Object?>{'ref': ref},
    );
    final data = response.data?['data'];
    final signedUrl = (data is Map ? data['signedUrl']?.toString() : null) ?? '';
    if (signedUrl.isNotEmpty) {
      _cache[ref] = _CachedSignedUrl(
        signedUrl,
        DateTime.now().add(const Duration(minutes: 10)),
      );
    }
    return signedUrl;
  }
}
