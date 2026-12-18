class DirectChatConversation {
  const DirectChatConversation({
    required this.id,
    required this.type,
    this.shiftId,
    this.shiftCode,
    this.shiftName,
    this.targetUserId,
    required this.targetUserName,
    this.targetUserPhone,
    this.lastMessagePreview,
    this.lastMessageAt,
    this.unreadCount = 0,
  });

  final String id;
  final String type;
  final String? shiftId;
  final String? shiftCode;
  final String? shiftName;
  final String? targetUserId;
  final String targetUserName;
  final String? targetUserPhone;
  final String? lastMessagePreview;
  final DateTime? lastMessageAt;
  final int unreadCount;

  bool get isShift => type == 'SHIFT';

  factory DirectChatConversation.fromJson(Map<String, dynamic> json) {
    final rawUnread = json['unreadCount'];
    final unread = rawUnread is num ? rawUnread.toInt() : 0;
    return DirectChatConversation(
      id: json['id']?.toString() ?? '',
      type: json['type']?.toString() ?? 'DIRECT',
      shiftId: json['shiftId']?.toString(),
      shiftCode: json['shiftCode']?.toString(),
      shiftName: json['shiftName']?.toString(),
      targetUserId: json['targetUserId']?.toString(),
      targetUserName: (json['targetUserName']?.toString() ?? '').trim().isNotEmpty
          ? json['targetUserName'].toString().trim()
          : 'Ban tổ chức',
      targetUserPhone: json['targetUserPhone']?.toString(),
      lastMessagePreview: json['lastMessagePreview']?.toString(),
      lastMessageAt: json['lastMessageAt'] != null
          ? DateTime.tryParse(json['lastMessageAt'].toString())?.toLocal()
          : null,
      unreadCount: unread,
    );
  }

  Map<String, dynamic> toJson() => {
        'id': id,
        'type': type,
        if (shiftId != null) 'shiftId': shiftId,
        if (shiftCode != null) 'shiftCode': shiftCode,
        if (shiftName != null) 'shiftName': shiftName,
        if (targetUserId != null) 'targetUserId': targetUserId,
        'targetUserName': targetUserName,
        if (targetUserPhone != null) 'targetUserPhone': targetUserPhone,
        if (lastMessagePreview != null) 'lastMessagePreview': lastMessagePreview,
        if (lastMessageAt != null) 'lastMessageAt': lastMessageAt!.toUtc().toIso8601String(),
        'unreadCount': unreadCount,
      };
}

class DirectChatMessage {
  const DirectChatMessage({
    required this.id,
    required this.conversationId,
    required this.senderId,
    required this.senderName,
    required this.senderRole,
    required this.messageText,
    this.attachmentUrl,
    this.createdAt,
    required this.isMe,
  });

  final String id;
  final String conversationId;
  final String senderId;
  final String senderName;
  final String senderRole;
  final String messageText;
  final String? attachmentUrl;
  final DateTime? createdAt;
  final bool isMe;

  factory DirectChatMessage.fromJson(Map<String, dynamic> json) {
    return DirectChatMessage(
      id: json['id']?.toString() ?? '',
      conversationId: json['conversationId']?.toString() ?? '',
      senderId: json['senderId']?.toString() ?? '',
      senderName: json['senderName']?.toString() ?? 'Người dùng',
      senderRole: json['senderRole']?.toString() ?? 'USER',
      messageText: json['messageText']?.toString() ?? '',
      attachmentUrl: json['attachmentUrl']?.toString(),
      createdAt: json['createdAt'] != null
          ? DateTime.tryParse(json['createdAt'].toString())?.toLocal()
          : null,
      isMe: json['isMe'] == true,
    );
  }
}

class DirectChatDetail {
  const DirectChatDetail({
    required this.conversation,
    required this.messages,
  });

  final DirectChatConversation conversation;
  final List<DirectChatMessage> messages;
}

