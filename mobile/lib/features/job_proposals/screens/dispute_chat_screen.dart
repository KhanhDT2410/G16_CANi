import 'dart:async';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:cani/app/cani_tokens.dart';
import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';
import 'package:cani/shared/widgets/chat_date_separator.dart';
import '../data/proposal_repository.dart';
import '../models/dispute_models.dart';
import '../widgets/dispute_chat_bubble.dart';
import '../widgets/dispute_chat_input_bar.dart';

class DisputeChatScreen extends ConsumerStatefulWidget {
  final String disputeId;
  final String disputeTitle;
  final String initialStatus;

  const DisputeChatScreen({
    super.key,
    required this.disputeId,
    required this.disputeTitle,
    this.initialStatus = 'OPEN',
  });

  @override
  ConsumerState<DisputeChatScreen> createState() => _DisputeChatScreenState();
}

class _DisputeChatScreenState extends ConsumerState<DisputeChatScreen> {
  final ScrollController _scrollCtrl = ScrollController();
  Timer? _timer;
  List<DisputeChatMessageItem> _messages = [];
  late String _disputeStatus;
  bool _isLoading = true;
  bool _isSending = false;
  String? _initialError;

  @override
  void initState() {
    super.initState();
    _disputeStatus = widget.initialStatus;
    _fetchChat(initial: true);
    _timer = Timer.periodic(const Duration(milliseconds: 2500), (_) => _fetchChat(initial: false));
  }

  @override
  void dispose() {
    _timer?.cancel();
    _scrollCtrl.dispose();
    super.dispose();
  }

  Future<void> _fetchChat({bool initial = false}) async {
    try {
      final repo = ref.read(proposalRepositoryProvider);
      final data = await repo.fetchDisputeChat(widget.disputeId);
      if (!mounted) return;

      final oldLen = _messages.length;
      setState(() {
        _messages = data.messages;
        _disputeStatus = data.disputeStatus;
        _initialError = null;
        if (initial) _isLoading = false;
      });

      if (initial) {
        repo.markDisputeChatRead(widget.disputeId);
        _scrollToBottom();
      } else if (data.messages.length > oldLen) {
        _scrollToBottom();
      }
    } catch (e) {
      if (initial && mounted) {
        setState(() {
          _isLoading = false;
          _initialError = AppErrorFormatter.format(
            e,
            fallback: 'Không thể tải lịch sử trao đổi. Vui lòng thử lại.',
          );
        });
      }
    }
  }

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollCtrl.hasClients) {
        _scrollCtrl.animateTo(
          _scrollCtrl.position.maxScrollExtent + 60,
          duration: const Duration(milliseconds: 250),
          curve: Curves.easeOut,
        );
      }
    });
  }

  Future<void> _handleSend(String text, String? attachmentUrl) async {
    final tempMsg = DisputeChatMessageItem(
      id: 'temp-${DateTime.now().millisecondsSinceEpoch}',
      conversationId: 'temp',
      senderId: 'me',
      senderName: 'Tôi',
      senderRole: 'WORKER',
      messageText: text,
      attachmentUrl: attachmentUrl,
      isMe: true,
      createdAt: DateTime.now(),
    );

    setState(() {
      _messages = [..._messages, tempMsg];
      _isSending = true;
    });
    _scrollToBottom();

    try {
      final repo = ref.read(proposalRepositoryProvider);
      final sent = await repo.sendDisputeChatMessage(
        widget.disputeId,
        text,
        attachmentUrl: attachmentUrl,
      );
      if (mounted) {
        setState(() {
          _messages = _messages.map((m) => m.id == tempMsg.id ? sent : m).toList();
          _isSending = false;
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _messages = _messages.where((m) => m.id != tempMsg.id).toList();
          _isSending = false;
        });
        CaniSnackBar.show(
          context,
          message: AppErrorFormatter.format(e, fallback: 'Chưa gửi được tin nhắn. Vui lòng thử lại.'),
          tone: CaniNoticeTone.error,
          actionLabel: 'Gửi lại',
          onAction: () => _handleSend(text, attachmentUrl),
        );
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    final isClosed = WorkerDisputeItem.isChatLockedStatus(_disputeStatus);

    return Scaffold(
      backgroundColor: cani.canvas,
      appBar: AppBar(
        elevation: 0.5,
        backgroundColor: cani.surface,
        title: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              widget.disputeTitle,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w800),
            ),
            Row(
              children: [
                Container(
                  width: 7,
                  height: 7,
                  decoration: BoxDecoration(
                    color: isClosed ? cani.success : cani.brand,
                    shape: BoxShape.circle,
                  ),
                ),
                const SizedBox(width: 5),
                Flexible(
                  child: Text(
                    isClosed ? 'Đã phán quyết cuối cùng' : 'Trực tiếp với Trọng tài Chăm sóc khách hàng',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 11, color: cani.textMuted, fontWeight: FontWeight.w600),
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
      body: Column(
        children: [
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
            color: cani.brandSoft,
            child: Row(
              children: [
                Icon(Icons.shield_outlined, size: 16, color: cani.brand),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    'Kênh trao đổi độc lập với Chăm sóc khách hàng để làm rõ chứng cứ và bảo vệ quyền lợi của bạn.',
                    style: TextStyle(fontSize: 11.5, color: cani.brand, fontWeight: FontWeight.w600),
                  ),
                ),
              ],
            ),
          ),
          Expanded(
            child: _isLoading
                ? const Center(child: CircularProgressIndicator())
                : _initialError != null && _messages.isEmpty
                    ? Center(
                        child: Padding(
                          padding: const EdgeInsets.all(24),
                          child: Column(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Icon(Icons.cloud_off_rounded, size: 42, color: cani.danger),
                              const SizedBox(height: 10),
                              Text(
                                _initialError!,
                                textAlign: TextAlign.center,
                                style: TextStyle(
                                  fontSize: 13.5,
                                  fontWeight: FontWeight.w700,
                                  color: cani.textMain,
                                ),
                              ),
                              const SizedBox(height: 12),
                              FilledButton.icon(
                                onPressed: () {
                                  setState(() {
                                    _isLoading = true;
                                    _initialError = null;
                                  });
                                  _fetchChat(initial: true);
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
                              padding: const EdgeInsets.symmetric(horizontal: 24),
                              child: Column(
                                mainAxisSize: MainAxisSize.min,
                                children: [
                                  Icon(Icons.forum_outlined, size: 48, color: cani.textMuted),
                                  const SizedBox(height: 10),
                                  Text(
                                    'Chưa có trao đổi nào',
                                    style: TextStyle(fontSize: 14, fontWeight: FontWeight.w700, color: cani.textMain),
                                  ),
                                  const SizedBox(height: 4),
                                  Text(
                                    'Hãy gửi ý kiến giải trình hoặc chứng cứ bổ sung để Chăm sóc khách hàng hỗ trợ đối soát.',
                                    textAlign: TextAlign.center,
                                    style: TextStyle(fontSize: 12, color: cani.textMuted),
                                  ),
                                ],
                              ),
                            ),
                          )
                        : ListView.builder(
                            controller: _scrollCtrl,
                            padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
                            itemCount: _messages.length,
                            itemBuilder: (_, idx) {
                              final msg = _messages[idx];
                              final prevMsg = idx > 0 ? _messages[idx - 1] : null;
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
                                  DisputeChatBubble(message: msg),
                                ],
                              );
                            },
                          ),
          ),
          SafeArea(
            top: false,
            child: DisputeChatInputBar(
              onSend: _handleSend,
              isSending: _isSending,
              isClosed: isClosed,
            ),
          ),
        ],
      ),
    );
  }
}
