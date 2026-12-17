import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/app/cani_tokens.dart';
import 'package:cani/features/direct_chat/data/direct_chat_repository.dart';
import 'package:cani/features/direct_chat/models/direct_chat_models.dart';
import 'package:cani/features/direct_chat/providers/worker_direct_chat_provider.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';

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

class _WorkerDirectChatThreadScreenState extends ConsumerState<WorkerDirectChatThreadScreen> {
  final TextEditingController _controller = TextEditingController();
  final ScrollController _scrollController = ScrollController();
  List<DirectChatMessage> _messages = const [];
  bool _loading = true;
  bool _sending = false;
  Timer? _poller;

  @override
  void initState() {
    super.initState();
    _fetchMessages(initial: true);
    _poller = Timer.periodic(const Duration(seconds: 3), (_) => _fetchMessages());
  }

  @override
  void dispose() {
    _poller?.cancel();
    _controller.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  Future<void> _fetchMessages({bool initial = false}) async {
    try {
      final detail = await ref
          .read(directChatRepositoryProvider)
          .fetchConversationDetail(widget.conversation.id);
      if (!mounted || detail == null) return;
      final hadMore = detail.messages.length > _messages.length;
      setState(() {
        _messages = detail.messages;
        _loading = false;
      });
      if (initial || hadMore) {
        ref.read(workerDirectChatProvider.notifier).refreshUnreadCount();
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (_scrollController.hasClients) {
            _scrollController.jumpTo(_scrollController.position.maxScrollExtent);
          }
        });
      }
    } catch (_) {
      if (mounted && initial) {
        setState(() => _loading = false);
      }
    }
  }

  Future<void> _handleSend() async {
    final text = _controller.text.trim();
    if (text.isEmpty || _sending) return;

    setState(() => _sending = true);
    _controller.clear();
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
      ref.read(workerDirectChatProvider.notifier).loadConversations();
    } catch (_) {
      if (!mounted) return;
      _controller.text = text;
      CaniSnackBar.show(
        context,
        message: 'Không thể gửi tin nhắn. Vui lòng thử lại.',
        tone: CaniNoticeTone.error,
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

    return Scaffold(
      appBar: AppBar(
        title: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(conv.targetUserName, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
            Text(subtitle, style: TextStyle(fontSize: 12, color: cani.textMuted)),
          ],
        ),
      ),
      body: Column(
        children: [
          Expanded(
            child: _loading
                ? const Center(child: CircularProgressIndicator())
                : _messages.isEmpty
                    ? Center(
                        child: Text(
                          'Chưa có tin nhắn nào. Hãy gửi lời chào đến Ban tổ chức.',
                          style: TextStyle(color: cani.textMuted, fontSize: 13.5),
                        ),
                      )
                    : ListView.separated(
                        controller: _scrollController,
                        padding: const EdgeInsets.all(14),
                        itemCount: _messages.length,
                        separatorBuilder: (_, _) => const SizedBox(height: 8),
                        itemBuilder: (context, index) {
                          final msg = _messages[index];
                          return Align(
                            alignment: msg.isMe ? Alignment.centerRight : Alignment.centerLeft,
                            child: Container(
                              constraints: BoxConstraints(
                                maxWidth: MediaQuery.of(context).size.width * 0.76,
                              ),
                              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
                              decoration: BoxDecoration(
                                color: msg.isMe ? cani.brand : cani.surface,
                                borderRadius: BorderRadius.circular(12),
                                border: msg.isMe ? null : Border.all(color: cani.border),
                              ),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    msg.messageText,
                                    style: TextStyle(
                                      color: msg.isMe ? Colors.white : cani.textMain,
                                      fontSize: 14,
                                    ),
                                  ),
                                  if (msg.createdAt != null) ...[
                                    const SizedBox(height: 4),
                                    Text(
                                      '${msg.createdAt!.hour.toString().padLeft(2, '0')}:${msg.createdAt!.minute.toString().padLeft(2, '0')}',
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
                        },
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
                children: [
                  Expanded(
                    child: TextField(
                      controller: _controller,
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
                    onPressed: _sending ? null : _handleSend,
                    icon: const Icon(Icons.send_rounded, size: 20),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

