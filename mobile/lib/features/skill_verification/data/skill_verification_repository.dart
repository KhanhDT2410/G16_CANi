import 'dart:typed_data';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/features/skill_verification/models/skill_models.dart';

final skillVerificationRepositoryProvider = Provider<SkillVerificationRepository>((ref) {
  final dio = ref.watch(dioProvider);
  return SkillVerificationRepository(dio);
});

class SkillVerificationRepository {
  static const _verificationTimeout = Duration(seconds: 100);
  final Dio _dio;

  SkillVerificationRepository(this._dio);

  Future<List<SkillModel>> getTaxonomy() async {
    try {
      final response = await _dio.get('/v1/workers/skills/taxonomy');
      final data = response.data['data'] as List<dynamic>? ?? [];
      return data.map((e) => SkillModel.fromJson(e as Map<String, dynamic>)).toList();
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải danh mục kỹ năng.'));
    }
  }

  Future<List<WorkerSkillPointModel>> getSkillPoints() async {
    try {
      final response = await _dio.get('/v1/workers/skills/points');
      final data = response.data['data'] as List<dynamic>? ?? [];
      return data.map((e) => WorkerSkillPointModel.fromJson(e as Map<String, dynamic>)).toList();
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải bảng điểm kỹ năng.'));
    }
  }

  Future<List<SkillVerificationResult>> getHistory() async {
    try {
      final response = await _dio.get('/v1/workers/skills/history');
      final data = response.data['data'] as List<dynamic>? ?? [];
      return data.map((e) => SkillVerificationResult.fromJson(e as Map<String, dynamic>)).toList();
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải lịch sử thẩm định.'));
    }
  }

  static const _imageExtensions = {'jpg', 'jpeg', 'png', 'webp'};

  DioMediaType _mediaTypeForFile(String fileName) {
    final lower = fileName.toLowerCase();
    if (lower.endsWith('.pdf')) return DioMediaType('application', 'pdf');
    if (lower.endsWith('.png')) return DioMediaType('image', 'png');
    if (lower.endsWith('.webp')) return DioMediaType('image', 'webp');
    return DioMediaType('image', 'jpeg');
  }

  ({String fileName, DioMediaType contentType}) _resolveUploadMetadata(
    Uint8List bytes,
    String fileName,
  ) {
    final detected = _detectMagicMime(bytes);
    if (detected == null) {
      return (fileName: fileName, contentType: _mediaTypeForFile(fileName));
    }

    final dotIdx = fileName.lastIndexOf('.');
    final hasExt = dotIdx > 0 && dotIdx < fileName.length - 1;
    final ext = hasExt ? fileName.substring(dotIdx + 1).toLowerCase() : '';

    if (detected.isImage && (!hasExt || _imageExtensions.contains(ext))) {
      final normalizedName = hasExt
          ? '${fileName.substring(0, dotIdx)}.${detected.ext}'
          : '$fileName.${detected.ext}';
      return (fileName: normalizedName, contentType: detected.mediaType);
    }

    return (fileName: fileName, contentType: detected.mediaType);
  }

  ({DioMediaType mediaType, String ext, bool isImage})? _detectMagicMime(
    Uint8List bytes,
  ) {
    if (bytes.length >= 3 &&
        bytes[0] == 0xFF &&
        bytes[1] == 0xD8 &&
        bytes[2] == 0xFF) {
      return (
        mediaType: DioMediaType('image', 'jpeg'),
        ext: 'jpg',
        isImage: true,
      );
    }
    if (bytes.length >= 8 &&
        bytes[0] == 0x89 &&
        bytes[1] == 0x50 &&
        bytes[2] == 0x4E &&
        bytes[3] == 0x47 &&
        bytes[4] == 0x0D &&
        bytes[5] == 0x0A &&
        bytes[6] == 0x1A &&
        bytes[7] == 0x0A) {
      return (
        mediaType: DioMediaType('image', 'png'),
        ext: 'png',
        isImage: true,
      );
    }
    if (bytes.length >= 12 &&
        bytes[0] == 0x52 && // R
        bytes[1] == 0x49 && // I
        bytes[2] == 0x46 && // F
        bytes[3] == 0x46 && // F
        bytes[8] == 0x57 && // W
        bytes[9] == 0x45 && // E
        bytes[10] == 0x42 && // B
        bytes[11] == 0x50) { // P
      return (
        mediaType: DioMediaType('image', 'webp'),
        ext: 'webp',
        isImage: true,
      );
    }
    if (bytes.length >= 5 &&
        bytes[0] == 0x25 && // %
        bytes[1] == 0x50 && // P
        bytes[2] == 0x44 && // D
        bytes[3] == 0x46 && // F
        bytes[4] == 0x2D) { // -
      return (
        mediaType: DioMediaType('application', 'pdf'),
        ext: 'pdf',
        isImage: false,
      );
    }
    return null;
  }

  Future<SkillVerificationResult> submitVerification({
    required Uint8List fileBytes,
    required String fileName,
    String? skillId,
    String? notes,
  }) async {
    return _uploadVerification(
      path: '/v1/workers/skills/verify',
      fileBytes: fileBytes,
      fileName: fileName,
      skillId: skillId,
      notes: notes,
    );
  }

  Future<SkillVerificationResult> resubmitVerification({
    required String verificationId,
    required Uint8List fileBytes,
    required String fileName,
    String? skillId,
    String? notes,
  }) async {
    return _uploadVerification(
      path: '/v1/workers/skills/verifications/$verificationId/resubmit',
      fileBytes: fileBytes,
      fileName: fileName,
      skillId: skillId,
      notes: notes,
    );
  }

  Future<SkillVerificationResult> _uploadVerification({
    required String path,
    required Uint8List fileBytes,
    required String fileName,
    String? skillId,
    String? notes,
  }) async {
    try {
      final resolved = _resolveUploadMetadata(fileBytes, fileName);
      final formData = FormData.fromMap({
        'file': MultipartFile.fromBytes(
          fileBytes,
          filename: resolved.fileName,
          contentType: resolved.contentType,
        ),
        if (skillId != null && skillId.isNotEmpty) 'skillId': skillId,
        if (notes != null && notes.isNotEmpty) 'notes': notes,
      });

      final response = await _dio.post(
        path,
        data: formData,
        options: Options(
          contentType: 'multipart/form-data',
          sendTimeout: const Duration(seconds: 45),
          receiveTimeout: _verificationTimeout,
        ),
      );

      final data = response.data['data'] as Map<String, dynamic>;
      return SkillVerificationResult.fromJson(data);
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Lỗi không xác định khi gửi tài liệu.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi tài liệu thẩm định.'));
    }
  }

  Future<SkillVerificationResult> retryVerification(String verificationId) async {
    try {
      final response = await _dio.post(
        '/v1/workers/skills/verifications/$verificationId/retry',
        options: Options(receiveTimeout: _verificationTimeout),
      );
      final data = response.data['data'] as Map<String, dynamic>;
      return SkillVerificationResult.fromJson(data);
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Lỗi khi thử lại xác minh chứng chỉ.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể thử lại xác minh chứng chỉ.'));
    }
  }

  Future<List<WorkerSkillItem>> getMySkills() async {
    try {
      final response = await _dio.get('/v1/workers/skills/my-skills');
      final data = response.data['data'] as List<dynamic>? ?? [];
      return data.map((e) => WorkerSkillItem.fromJson(e as Map<String, dynamic>)).toList();
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải danh sách kỹ năng đã kích hoạt.'));
    }
  }

  Future<List<WorkerSkillItem>> declareSkills(List<Map<String, dynamic>> skills) async {
    try {
      final response = await _dio.post(
        '/v1/workers/skills/declare',
        data: {'skills': skills},
      );
      final data = response.data['data'] as List<dynamic>? ?? [];
      return data.map((e) => WorkerSkillItem.fromJson(e as Map<String, dynamic>)).toList();
    } on DioException catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Lỗi khi khai báo kỹ năng.'));
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể khai báo kỹ năng.'));
    }
  }
}
