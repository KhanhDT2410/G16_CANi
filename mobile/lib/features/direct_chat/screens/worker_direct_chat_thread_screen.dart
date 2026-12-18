import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/app/cani_tokens.dart';
import 'package:cani/features/direct_chat/data/direct_chat_repository.dart';
import 'package:cani/features/direct_chat/models/direct_chat_models.dart';
import 'package:cani/features/direct_chat/providers/worker_direct_chat_provider.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';
import 'package:cani/shared/widgets/chat_date_separator.dart';

class WorkerDirectChatThreadScreen extends ConsumerStatefulWidget {
  const WorkerDirectChatThreadScreen({
    super.key,
    required this.conversation,
  });

  final DirectChatConversation conversation;

  @override
  ConsumerState<WorkerDirectChatThreadScreen> createState() =>
      _WorkerDirectChatThreadScreenState();
}

class _WorkerDirectChatThreadScreenState
    extends ConsumerState<WorkerDirectChatThreadScreen> {
  static const List<String> _shiftQuickReplies = [
    'Tôi đã có mặt tại điểm tập kết sự kiện',
    'Nhờ Ban tổ chức mở mã QR vào ca giúp tôi',
    'Tôi đã hoàn tất công việc, nhờ Ban tổ chức kiểm tra',
    'Cần hỗ trợ xử lý tình huống tại vị trí trực',
  ];

  static const List<String> _directQuickReplies = [
    'Chào Ban tổ chức, tôi cần trao đổi thêm về lịch làm việc',
    'Cảm ơn Ban tổ chức đã hỗ trợ',
  ];

  final TextEditingController _controller = TextEditingController();
  final ScrollController _scrollController = ScrollController();
  List<DirectChatMessage> _messages = const [];
  bool _loading = true;
  bool _sending = false;
  String? _loadError;
  Timer? _poller;

  @override
  void initState() {
    super.initState();
    _fetchMessages(initial: true);
    _poller = Timer.periodic(
      const Duration(seconds: 3),
      (_) => _fetchMessages(),
    );
  }

  @override
  void dispose() {
    _poller?.cancel();
    _controller.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  bool get _isNearBottom {
    if (!_scrollController.hasClients) return true;
    final pos = _scrollController.position;
    return (pos.maxScrollExtent - pos.pixels) < 140;
  }

  void _scrollToBottom({bool animated = true}) {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!_scrollController.hasClients) return;
      final target = _scrollController.position.maxScrollExtent;
      if (animated) {
        _scrollController.animateTo(
          target,
          duration: const Duration(milliseconds: 220),
          curve: Curves.easeOut,
        );
      } else {
        _scrollController.jumpTo(target);
      }
    });
  }

  Future<void> _fetchMessages({bool initial = false}) async {
    try {
      final detail = await ref
          .read(directChatRepositoryProvider)
          .fetchConversationDetail(widget.conversation.id);
      if (!mounted) return;
      if (detail == null) {
        if (initial) {
          setState(() {
            _loading = false;
            _loadError = 'Không thể tải nội dung cuộc trò chuyện.';
          });
        }
        return;
      }

      final hadMore = detail.messages.length > _messages.length;
      final shouldStickToBottom = initial || (_isNearBottom && hadMore);

      setState(() {
        _messages = detail.messages;
        _loading = false;
        _loadError = null;
      });
      if (initial || hadMore) {
        ref.read(workerDirectChatProvider.notifier).refreshUnreadCount();
      }
      if (shouldStickToBottom) {
        _scrollToBottom(animated: !initial);
      }
    } catch (_) {
      if (mounted && initial) {
        setState(() {
          _loading = false;
          _loadError = 'Không thể kết nối máy chủ để tải tin nhắn.';
        });
      }
    }
  }

  Future<void> _handleSend([String? preset]) async {
    final text = (preset ?? _controller.text).trim();
    if (text.isEmpty || _sending) return;

    setState(() => _sending = true);
    if (preset == null) _controller.clear();
    try {
      final saved = await ref.read(directChatRepositoryProvider).sendMessage(
            conversationId: widget.conversation.id,
            messageText: text,
          );
      if (!mounted) return;
      if (saved != null) {
        setState(() => _messages = [..._messages, saved]);
      } else {
        await _fetchMessages();
      }
      _scrollToBottom();
      ref.read(workerDirectChatProvider.notifier).loadConversations();
    } catch (_) {
      if (!mounted) return;
      if (preset == null && _controller.text.isEmpty) {
        _controller.text = text;
      }
      CaniSnackBar.show(
        context,
        message: 'Không thể gửi tin nhắn. Vui lòng thử lại.',
        tone: CaniNoticeTone.error,
        actionLabel: 'Thử lại',
        onAction: () => _handleSend(text),
      );
    } finally {
      if (mounted) setState(() => _sending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    final conv = widget.conversation;
    final subtitle = conv.isShift && (conv.shiftCode?.isNotEmpty ?? false)
        ? 'Ca ${conv.shiftCode}${conv.shiftName != null ? ' • ${conv.shiftName}' : ''}'
        : 'Nhắn tin trực tiếp với Ban tổ chức';
    final quickReplies = conv.isShift ? _shiftQuickReplies : _directQuickReplies;

    return Scaffold(
      backgroundColor: cani.canvas,
      appBar: AppBar(
        backgroundColor: cani.surface,
        elevation: 0.5,
        title: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              conv.targetUserName,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w800),
            ),
            Text(
              subtitle,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(fontSize: 12, color: cani.textMuted, fontWeight: FontWeight.w500),
            ),
          ],
        ),
      ),
      body: Column(
        children: [
          Expanded(
            child: _loading
                ? const Center(child: CircularProgressIndicator())
                : _loadError != null && _messages.isEmpty
                    ? Center(
                        child: Padding(
                          padding: const EdgeInsets.all(24),
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.cloud_off_rounded, size: 42, color: cani.danger),
                              const SizedBox(height: 10),
                              Text(
                                _loadError!,
                                textAlign: TextAlign.center,
                                style: TextStyle(
                                  color: cani.textMain,
                                  fontWeight: FontWeight.w700,
                                  fontSize: 14,
                                ),
                              ),
                              const SizedBox(height: 12),
                              FilledButton.icon(
                                onPressed: () {
                                  setState(() {
                                    _loading = true;
                                    _loadError = null;
                                  });
                                  _fetchMessages(initial: true);
                                },
                                icon: const Icon(Icons.refresh_rounded, size: 17),
                                label: const Text('Thử lại'),
                                style: FilledButton.styleFrom(backgroundColor: cani.brand),
                              ),
                            ],
                          ),
                        ),
                      )
                    : _messages.isEmpty
                        ? Center(
                            child: Padding(
                              padding: const EdgeInsets.symmetric(horizontal: 28),
                              child: Column(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  Icon(Icons.forum_outlined, size: 44, color: cani.textMuted),
                                  const SizedBox(height: 10),
                                  Text(
                                    'Chưa có tin nhắn nào. Hãy chọn mẫu bên dưới hoặc nhắn lời chào đến Ban tổ chức.',
                                    textAlign: TextAlign.center,
                                    style: TextStyle(color: cani.textMuted, fontSize: 13.5, height: 1.4),
                                  ),
                                ],
                              ),
                            ),
                          )
                        : ListView.builder(
                            controller: _scrollController,
                            padding: const EdgeInsets.fromLTRB(14, 12, 14, 14),
                            itemCount: _messages.length,
                            itemBuilder: (context, index) {
                              final msg = _messages[index];
                              final prevMsg = index > 0 ? _messages[index - 1] : null;
                              final showDateHeader = msg.createdAt != null &&
                                  (prevMsg == null ||
                                      !ChatDateUtils.isSameLocalDay(
                                        prevMsg.createdAt,
                                        msg.createdAt,
                                      ));

                              return Column(
                                crossAxisAlignment: CrossAxisAlignment.stretch,
                                children: [
                                  if (showDateHeader) ChatDateSeparator(date: msg.createdAt!),
                                  Padding(
                                    padding: const EdgeInsets.only(bottom: 8),
                                    child: _buildMessageBubble(cani, msg),
                                  ),
                                ],
                              );
                            },
                          ),
          ),
          Container(
            width: double.infinity,
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 7),
            decoration: BoxDecoration(
              color: cani.surface,
              border: Border(top: BorderSide(color: cani.border)),
            ),
            child: SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: quickReplies.map((tpl) {
                  return Padding(
                    padding: const EdgeInsets.only(right: 8),
                    child: ActionChip(
                      label: Text(
                        tpl,
                        style: TextStyle(
                          fontSize: 11.5,
                          fontWeight: FontWeight.w600,
                          color: cani.brand,
                        ),
                      ),
                      backgroundColor: cani.brandSoft,
                      side: BorderSide(color: cani.brand.withValues(alpha: 0.28)),
                      padding: const EdgeInsets.symmetric(horizontal: 4),
                      materialTapTargetSize: MaterialTapTargetSize.shrinkWrap,
                      onPressed: _sending ? null : () => _handleSend(tpl),
                    ),
                  );
                }).toList(),
              ),
            ),
          ),
          Container(
            padding: const EdgeInsets.fromLTRB(12, 8, 12, 12),
            decoration: BoxDecoration(
              color: cani.surface,
              border: Border(top: BorderSide(color: cani.border)),
            ),
            child: SafeArea(
              top: false,
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  Expanded(
                    child: TextField(
                      controller: _controller,
                      minLines: 1,
                      maxLines: 4,
                      textCapitalization: TextCapitalization.sentences,
                      textInputAction: TextInputAction.send,
                      onSubmitted: (_) => _handleSend(),
                      decoration: InputDecoration(
                        hintText: 'Nhập tin nhắn cho Ban tổ chức...',
                        isDense: true,
                        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                        border: OutlineInputBorder(borderRadius: BorderRadius.circular(20)),
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  IconButton.filled(
                    onPressed: _sending ? null : () => _handleSend(),
                    style: IconButton.styleFrom(backgroundColor: cani.brand),
                    icon: _sending
                        ? const SizedBox(
                            width: 18,
                            height: 18,
                            child: CircularProgressIndicator(
                              strokeWidth: 2,
                              color: Colors.white,
                            ),
                          )
                        : const Icon(Icons.send_rounded, size: 20),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildMessageBubble(CaniTokens cani, DirectChatMessage msg) {
    return Align(
      alignment: msg.isMe ? Alignment.centerRight : Alignment.centerLeft,
      child: Container(
        constraints: BoxConstraints(
          maxWidth: MediaQuery.of(context).size.width * 0.78,
        ),
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
        decoration: BoxDecoration(
          color: msg.isMe ? cani.brand : cani.surface,
          borderRadius: BorderRadius.only(
            topLeft: const Radius.circular(14),
            topRight: const Radius.circular(14),
            bottomLeft: Radius.circular(msg.isMe ? 14 : 4),
            bottomRight: Radius.circular(msg.isMe ? 4 : 14),
          ),
          border: msg.isMe ? null : Border.all(color: cani.border),
        ),
        child: Column(
          crossAxisAlignment:
              msg.isMe ? CrossAxisAlignment.end : CrossAxisAlignment.start,
          children: [
            if (!msg.isMe) ...[
              Text(
                msg.senderName,
                style: TextStyle(
                  fontSize: 11,
                  fontWeight: FontWeight.w700,
                  color: cani.brand,
                ),
              ),
              const SizedBox(height: 3),
            ],
            Text(
              msg.messageText,
              style: TextStyle(
                color: msg.isMe ? Colors.white : cani.textMain,
                fontSize: 14,
                height: 1.38,
              ),
            ),
            if (msg.createdAt != null) ...[
              const SizedBox(height: 4),
              Text(
                ChatDateUtils.formatClockTime(msg.createdAt!),
                style: TextStyle(
                  fontSize: 10.5,
                  color: msg.isMe ? Colors.white70 : cani.textMuted,
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
