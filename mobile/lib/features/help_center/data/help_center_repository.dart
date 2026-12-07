import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/features/help_center/models/help_center_models.dart';

final helpCenterRepositoryProvider = Provider<HelpCenterRepository>((ref) {
  final dio = ref.watch(dioProvider);
  return HelpCenterRepository(dio);
});

class HelpCenterRepository {
  final Dio _dio;

  HelpCenterRepository(this._dio);

  /// Lấy danh sách câu hỏi thường gặp đã xuất bản (mặc định chỉ lấy nhóm WORKER và chung)
  Future<List<FaqItemModel>> fetchFaqs({String? category, String targetRole = 'WORKER'}) async {
    try {
      final queryParams = <String, dynamic>{
        'targetRole': targetRole,
        if (category != null && category.isNotEmpty) 'category': category,
      };

      final res = await _dio.get(
        '/v1/faqs',
        queryParameters: queryParams,
      );

      final body = res.data;
      if (body != null && body['data'] is List) {
        final list = body['data'] as List<dynamic>;
        return list.map((item) => FaqItemModel.fromJson(item as Map<String, dynamic>)).toList();
      }
      return const [];
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải danh sách câu hỏi thường gặp.'));
    }
  }

  /// Xem chi tiết câu hỏi thường gặp và tăng lượt xem
  Future<FaqItemModel> fetchFaqDetail(String id) async {
    try {
      final res = await _dio.get('/v1/faqs/$id');
      final body = res.data;
      if (body != null && body['data'] != null) {
        return FaqItemModel.fromJson(body['data'] as Map<String, dynamic>);
      }
      throw Exception('Không tìm thấy dữ liệu câu hỏi');
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải chi tiết câu hỏi.'));
    }
  }

  /// Lấy danh sách các yêu cầu hỗ trợ của người dùng hiện tại
  Future<List<SupportTicketModel>> fetchMyTickets() async {
    try {
      final res = await _dio.get('/v1/support/tickets/my');
      final body = res.data;
      if (body != null && body['data'] is List) {
        final list = body['data'] as List<dynamic>;
        return list.map((item) => SupportTicketModel.fromJson(item as Map<String, dynamic>)).toList();
      }
      return const [];
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải danh sách yêu cầu hỗ trợ.'));
    }
  }

  /// Xem chi tiết phiếu yêu cầu hỗ trợ kèm luồng trao đổi
  Future<SupportTicketModel> fetchTicketDetail(String id) async {
    try {
      final res = await _dio.get('/v1/support/tickets/$id');
      final body = res.data;
      if (body != null && body['data'] != null) {
        return SupportTicketModel.fromJson(body['data'] as Map<String, dynamic>);
      }
      throw Exception('Không tìm thấy phiếu hỗ trợ');
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải chi tiết phiếu hỗ trợ.'));
    }
  }

  /// Tạo một phiếu yêu cầu hỗ trợ mới (Mô tả tối thiểu 30 ký tự)
  Future<SupportTicketModel> createTicket({
    required String category,
    required String subject,
    required String description,
    List<String> attachments = const [],
  }) async {
    try {
      final res = await _dio.post(
        '/v1/support/tickets',
        data: {
          'category': category,
          'subject': subject.trim(),
          'description': description.trim(),
          'attachments': attachments,
        },
      );
      final body = res.data;
      if (body != null && body['data'] != null) {
        return SupportTicketModel.fromJson(body['data'] as Map<String, dynamic>);
      }
      throw Exception('Phản hồi không hợp lệ từ máy chủ');
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tạo yêu cầu hỗ trợ.'));
    }
  }

  /// Phản hồi trao đổi trong phiếu hỗ trợ
  Future<SupportTicketModel> replyTicket({
    required String ticketId,
    required String message,
    List<String> attachments = const [],
  }) async {
    try {
      final res = await _dio.post(
        '/v1/support/tickets/$ticketId/reply',
        data: {
          'message': message.trim(),
          'attachments': attachments,
        },
      );
      final body = res.data;
      if (body != null && body['data'] != null) {
        return SupportTicketModel.fromJson(body['data'] as Map<String, dynamic>);
      }
      throw Exception('Phản hồi không hợp lệ từ máy chủ');
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi phản hồi.'));
    }
  }

  /// Lấy phiên trò chuyện trực tuyến (kèm trạng thái ACTIVE/CLOSED/ESCALATED và tin nhắn)
  Future<SupportChatSessionModel> fetchMySupportChatSession() async {
    try {
      final res = await _dio.get('/v1/support/chat/my');
      final body = res.data;
      if (body is Map<String, Object?> && body['data'] is Map<String, Object?>) {
        final dataMap = body['data'] as Map<String, Object?>;
        final conv = dataMap['conversation'];
        final status = conv is Map<String, Object?> && conv['status'] != null
            ? conv['status'].toString()
            : 'ACTIVE';
        final rawMessages = dataMap['messages'];
        final parsed = rawMessages is List<Object?>
            ? rawMessages
                .whereType<Map<String, Object?>>()
                .map((item) => SupportChatMessageModel.fromJson(Map<String, dynamic>.from(item)))
                .toList()
            : <SupportChatMessageModel>[];
        return SupportChatSessionModel(status: status, messages: parsed);
      }
      return const SupportChatSessionModel(status: 'ACTIVE', messages: []);
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể tải lịch sử trò chuyện.'));
    }
  }

  /// Lấy toàn bộ lịch sử trò chuyện trực tuyến với CSKH của người dùng hiện tại
  Future<List<SupportChatMessageModel>> fetchMySupportChat() async {
    final session = await fetchMySupportChatSession();
    return session.messages;
  }

  /// Gửi tin nhắn mới tới CSKH (hỗ trợ kèm mã ca làm việc nếu cần)
  Future<SupportChatMessageModel> sendSupportChatMessage({
    required String messageText,
    String? shiftId,
    String? attachmentUrl,
  }) async {
    try {
      final res = await _dio.post(
        '/v1/support/chat/send',
        data: {
          'messageText': messageText.trim(),
          if (shiftId != null && shiftId.isNotEmpty) 'shiftId': shiftId,
          if (attachmentUrl != null && attachmentUrl.isNotEmpty) 'attachmentUrl': attachmentUrl,
        },
      );
      final body = res.data;
      if (body != null && body['data'] != null) {
        return SupportChatMessageModel.fromJson(body['data'] as Map<String, dynamic>);
      }
      throw Exception('Phản hồi không hợp lệ từ máy chủ');
    } catch (e) {
      throw Exception(AppErrorFormatter.format(e, fallback: 'Không thể gửi tin nhắn hỗ trợ.'));
    }
  }
}
