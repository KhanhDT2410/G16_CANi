import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/features/direct_chat/models/direct_chat_models.dart';

final directChatRepositoryProvider = Provider<DirectChatRepository>((ref) {
  return DirectChatRepository(ref.watch(dioProvider));
});

class DirectChatRepository {
  const DirectChatRepository(this._dio);

  final Dio _dio;

  Future<int> fetchUnreadCount() async {
    final res = await _dio.get<Map<String, dynamic>>('/v1/chat/unread-count');
    final data = res.data?['data'];
    if (data is Map) {
      final raw = data['unreadMessages'] ?? data['unreadConversations'];
      if (raw is num) return raw.toInt();
    }
    if (data is num) return data.toInt();
    return 0;
  }

  Future<List<DirectChatConversation>> fetchMyConversations() async {
    final res = await _dio.get<Map<String, dynamic>>('/v1/chat/conversations');
    final raw = res.data?['data'];
    if (raw is! List) return const [];
    return raw
        .whereType<Map>()
        .map((e) => DirectChatConversation.fromJson(Map<String, dynamic>.from(e)))
        .where((c) => c.id.isNotEmpty)
        .toList();
  }

  Future<DirectChatDetail?> fetchConversationDetail(String conversationId) async {
    final res = await _dio.get<Map<String, dynamic>>('/v1/chat/conversations/$conversationId');
    final data = res.data?['data'];
    if (data is! Map) return null;
    final convRaw = data['conversation'];
    if (convRaw is! Map) return null;
    final conv = DirectChatConversation.fromJson(Map<String, dynamic>.from(convRaw));
    final msgsRaw = data['messages'];
    final messages = msgsRaw is List
        ? msgsRaw
            .whereType<Map>()
            .map((e) => DirectChatMessage.fromJson(Map<String, dynamic>.from(e)))
            .toList()
        : <DirectChatMessage>[];
    return DirectChatDetail(conversation: conv, messages: messages);
  }

  Future<DirectChatDetail?> openDirectConversation(String targetUserId) async {
    final res = await _dio.post<Map<String, dynamic>>('/v1/chat/direct/$targetUserId');
    final data = res.data?['data'];
    if (data is! Map) return null;
    final convRaw = data['conversation'];
    if (convRaw is! Map) return null;
    final conv = DirectChatConversation.fromJson(Map<String, dynamic>.from(convRaw));
    final msgsRaw = data['messages'];
    final messages = msgsRaw is List
        ? msgsRaw
            .whereType<Map>()
            .map((e) => DirectChatMessage.fromJson(Map<String, dynamic>.from(e)))
            .toList()
        : <DirectChatMessage>[];
    return DirectChatDetail(conversation: conv, messages: messages);
  }

  Future<DirectChatMessage?> sendMessage({
    required String conversationId,
    required String messageText,
  }) async {
    final res = await _dio.post<Map<String, dynamic>>(
      '/v1/chat/conversations/$conversationId/messages',
      data: <String, Object?>{
        'messageText': messageText.trim(),
      },
    );
    final data = res.data?['data'];
    if (data is Map) {
      return DirectChatMessage.fromJson(Map<String, dynamic>.from(data));
    }
    return null;
  }
}

