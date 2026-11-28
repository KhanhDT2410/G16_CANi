import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:cani/core/constants/api_constants.dart';
import 'package:cani/core/network/dio_client.dart';

DioException _buildDioError({
  required String method,
  required DioExceptionType type,
  Map<String, dynamic>? extra,
}) {
  return DioException(
    requestOptions: RequestOptions(
      path: '/v1/jobs',
      baseUrl: 'http://127.0.0.1:8080/api',
      method: method,
      extra: extra,
    ),
    type: type,
  );
}

void main() {
  group('ApiConstants.resolveBaseUrl', () {
    test('throws StateError in release mode when API_BASE_URL is empty', () {
      expect(
        () => ApiConstants.resolveBaseUrl(
          isRelease: true,
          isWeb: false,
          envUrl: '',
        ),
        throwsStateError,
      );
      expect(
        () => ApiConstants.resolveBaseUrl(
          isRelease: true,
          isWeb: true,
          envUrl: '   ',
        ),
        throwsStateError,
      );
    });

    test('throws StateError in release mode for invalid or non-http(s) URLs', () {
      for (final invalidUrl in [
        'api.cani.vn',
        'ftp://api.cani.vn',
        'https://',
      ]) {
        expect(
          () => ApiConstants.resolveBaseUrl(
            isRelease: true,
            isWeb: false,
            envUrl: invalidUrl,
          ),
          throwsStateError,
          reason: 'Expected StateError for "$invalidUrl"',
        );
      }
    });

    test('throws StateError in release mode for localhost or private/emulator IPs', () {
      for (final disallowedUrl in [
        'http://localhost:8080',
        'https://localhost/api',
        'http://127.0.0.1:8080',
        'http://192.168.1.10:8080',
        'http://10.0.2.2:8080',
        'https://10.10.0.5:8443',
        'http://172.16.0.12:8080',
      ]) {
        expect(
          () => ApiConstants.resolveBaseUrl(
            isRelease: true,
            isWeb: false,
            envUrl: disallowedUrl,
          ),
          throwsStateError,
          reason: 'Expected StateError for "$disallowedUrl"',
        );
      }
    });

    test('returns trimmed URL without trailing slash in release mode', () {
      expect(
        ApiConstants.resolveBaseUrl(
          isRelease: true,
          isWeb: false,
          envUrl: 'https://api.cani.vn/',
        ),
        'https://api.cani.vn',
      );
      expect(
        ApiConstants.resolveBaseUrl(
          isRelease: true,
          isWeb: true,
          envUrl: ' https://api.cani.vn/// ',
        ),
        'https://api.cani.vn',
      );
    });

    test('returns platform default URL in debug mode when envUrl is empty', () {
      expect(
        ApiConstants.resolveBaseUrl(
          isRelease: false,
          isWeb: false,
          envUrl: '',
        ),
        'http://127.0.0.1:8080',
      );
      expect(
        ApiConstants.resolveBaseUrl(
          isRelease: false,
          isWeb: true,
          envUrl: '',
        ),
        'http://localhost:8080',
      );
    });

    test('allows custom LAN URL in debug mode and trims trailing slash', () {
      expect(
        ApiConstants.resolveBaseUrl(
          isRelease: false,
          isWeb: false,
          envUrl: 'http://192.168.1.10:8080/',
        ),
        'http://192.168.1.10:8080',
      );
    });
  });

  group('shouldAttemptDebugLanFallback', () {
    test('always returns false when isDebugMode is false', () {
      final error = _buildDioError(
        method: 'GET',
        type: DioExceptionType.connectionError,
      );
      expect(
        shouldAttemptDebugLanFallback(
          isDebugMode: false,
          isWeb: false,
          error: error,
        ),
        isFalse,
      );
    });

    test('always returns false on web even in debug mode', () {
      final error = _buildDioError(
        method: 'GET',
        type: DioExceptionType.connectionError,
      );
      expect(
        shouldAttemptDebugLanFallback(
          isDebugMode: true,
          isWeb: true,
          error: error,
        ),
        isFalse,
      );
    });

    test('always returns false for mutating HTTP methods even in debug mode', () {
      for (final method in ['POST', 'PUT', 'PATCH', 'DELETE']) {
        final error = _buildDioError(
          method: method,
          type: DioExceptionType.connectionError,
        );
        expect(
          shouldAttemptDebugLanFallback(
            isDebugMode: true,
            isWeb: false,
            error: error,
          ),
          isFalse,
          reason: 'Method $method must never trigger LAN fallback retry',
        );
      }
    });

    test('returns true for safe GET and HEAD connection failures in debug mobile mode', () {
      final getError = _buildDioError(
        method: 'GET',
        type: DioExceptionType.connectionError,
      );
      final headError = _buildDioError(
        method: 'head',
        type: DioExceptionType.connectionTimeout,
      );

      expect(
        shouldAttemptDebugLanFallback(
          isDebugMode: true,
          isWeb: false,
          error: getError,
        ),
        isTrue,
      );
      expect(
        shouldAttemptDebugLanFallback(
          isDebugMode: true,
          isWeb: false,
          error: headError,
        ),
        isTrue,
      );
    });

    test('returns false for non-connection errors or already retried requests', () {
      final http500Error = _buildDioError(
        method: 'GET',
        type: DioExceptionType.badResponse,
      );
      final retriedError = _buildDioError(
        method: 'GET',
        type: DioExceptionType.connectionError,
        extra: {'retried_lan': true},
      );

      expect(
        shouldAttemptDebugLanFallback(
          isDebugMode: true,
          isWeb: false,
          error: http500Error,
        ),
        isFalse,
      );
      expect(
        shouldAttemptDebugLanFallback(
          isDebugMode: true,
          isWeb: false,
          error: retriedError,
        ),
        isFalse,
      );
    });
  });
}
