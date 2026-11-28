import 'package:flutter/foundation.dart';

/// API configuration constants.
///
/// In release mode, `API_BASE_URL` must be passed via `--dart-define`.
/// In debug/profile mode (development), fallback sandbox values are provided for local testing.
class ApiConstants {
  ApiConstants._();

  static const String _envApiBaseUrl = String.fromEnvironment(
    'API_BASE_URL',
    defaultValue: '',
  );

  static String get defaultBaseUrl {
    // Trên Web: localhost trỏ tới máy chủ đang chạy web
    if (kIsWeb) {
      return 'http://localhost:8080';
    }
    // Ưu tiên loopback 127.0.0.1 (qua adb reverse khi cắm USB); Dio fallback sẽ thử IP LAN/10.0.2.2 nếu không cắm cáp
    return 'http://127.0.0.1:8080';
  }

  /// Validates and normalizes `API_BASE_URL` for release builds.
  static String validateReleaseBaseUrl(String rawUrl) {
    final trimmed = rawUrl.trim();
    if (trimmed.isEmpty) {
      throw StateError(
        'Bản phát hành (Release) bắt buộc truyền API_BASE_URL qua --dart-define.',
      );
    }

    final uri = Uri.tryParse(trimmed);
    final scheme = uri?.scheme.toLowerCase();
    final host = uri?.host.toLowerCase() ?? '';
    if (uri == null ||
        (scheme != 'http' && scheme != 'https') ||
        !uri.hasAuthority ||
        host.isEmpty) {
      throw StateError(
        'API_BASE_URL không hợp lệ cho bản phát hành (Release): "$trimmed".',
      );
    }

    if (_isDisallowedReleaseHost(host)) {
      throw StateError(
        'API_BASE_URL không được trỏ tới localhost hoặc IP mạng nội bộ trong bản phát hành (Release): "$host".',
      );
    }

    return _stripTrailingSlashes(trimmed);
  }

  /// Resolves the effective API base URL for the current build mode and platform.
  static String resolveBaseUrl({
    required bool isRelease,
    required bool isWeb,
    required String envUrl,
  }) {
    if (isRelease) {
      return validateReleaseBaseUrl(envUrl);
    }

    final trimmed = envUrl.trim();
    if (trimmed.isNotEmpty) {
      return _stripTrailingSlashes(trimmed);
    }

    return isWeb ? 'http://localhost:8080' : 'http://127.0.0.1:8080';
  }

  static bool _isDisallowedReleaseHost(String host) {
    if (host == 'localhost' ||
        host.endsWith('.localhost') ||
        host.contains('localhost') ||
        host == '127.0.0.1' ||
        host == '::1' ||
        host == '0.0.0.0' ||
        host == '10.0.2.2' ||
        host.startsWith('127.') ||
        host.startsWith('192.168.') ||
        host.startsWith('10.')) {
      return true;
    }

    if (host.startsWith('172.')) {
      final segments = host.split('.');
      if (segments.length == 4) {
        final secondOctet = int.tryParse(segments[1]);
        if (secondOctet != null && secondOctet >= 16 && secondOctet <= 31) {
          return true;
        }
      }
    }

    return false;
  }

  static String _stripTrailingSlashes(String url) =>
      url.replaceFirst(RegExp(r'/+$'), '');

  static final String baseUrl = resolveBaseUrl(
    isRelease: kReleaseMode,
    isWeb: kIsWeb,
    envUrl: _envApiBaseUrl,
  );

  static const String apiPath = '/api';

  static const Duration connectTimeout = Duration(seconds: 6);
  static const Duration receiveTimeout = Duration(seconds: 10);

  static const String supabaseUrl = String.fromEnvironment(
    'SUPABASE_URL',
    defaultValue: 'https://hgnilsojrauajmyslhug.supabase.co',
  );

  static const String supabaseAnonKey = String.fromEnvironment(
    'SUPABASE_ANON_KEY',
    defaultValue:
        'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Imhnbmlsc29qcmF1YWpteXNsaHVnIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTE4MDU3MDcsImV4cCI6MjEwNzM4MTcwN30.25kiZ2qaQXl6oM3eJOHDCMYKR544OCsHNOwaVvhaGyw',
  );

  static const String googleWebClientId = String.fromEnvironment(
    'GOOGLE_WEB_CLIENT_ID',
    defaultValue:
        '498475929919-n3a74frl23n8ftq50nv0j1a9f54juj5s.apps.googleusercontent.com',
  );
}
