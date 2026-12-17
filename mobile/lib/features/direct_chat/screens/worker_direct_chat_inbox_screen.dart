import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/app/cani_tokens.dart';
import 'package:cani/features/direct_chat/providers/worker_direct_chat_provider.dart';
import 'package:cani/features/direct_chat/screens/worker_direct_chat_thread_screen.dart';

class WorkerDirectChatInboxScreen extends ConsumerStatefulWidget {
  const WorkerDirectChatInboxScreen({super.key});

  @override
  ConsumerState<WorkerDirectChatInboxScreen> createState() =>
      _WorkerDirectChatInboxScreenState();
}

class _WorkerDirectChatInboxScreenState extends ConsumerState<WorkerDirectChatInboxScreen> {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      ref.read(workerDirectChatProvider.notifier).loadConversations();
    });
  }

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    final state = ref.watch(workerDirectChatProvider);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Tin nhắn với Ban tổ chức'),
      ),
      body: state.isLoading && state.conversations.isEmpty
          ? const Center(child: CircularProgressIndicator())
          : state.conversations.isEmpty
              ? RefreshIndicator(
                  onRefresh: () => ref.read(workerDirectChatProvider.notifier).loadConversations(),
                  child: ListView(
                    physics: const AlwaysScrollableScrollPhysics(),
                    children: [
                      SizedBox(
                        height: MediaQuery.of(context).size.height * 0.55,
                        child: Center(
                          child: Padding(
                            padding: const EdgeInsets.symmetric(horizontal: 28),
                            child: Column(
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                Icon(Icons.chat_bubble_outline_rounded, size: 46, color: cani.textMuted),
                                const SizedBox(height: 12),
                                Text(
                                  'Chưa có cuộc trò chuyện nào',
                                  style: TextStyle(fontSize: 15.5, fontWeight: FontWeight.w700, color: cani.textMain),
                                ),
                                const SizedBox(height: 6),
                                Text(
                                  'Tin nhắn trực tiếp hoặc trao đổi theo ca làm việc với Ban tổ chức sẽ hiển thị tại đây.',
                                  textAlign: TextAlign.center,
                                  style: TextStyle(fontSize: 13, color: cani.textMuted),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                    ],
                  ),
                )
              : RefreshIndicator(
                  onRefresh: () => ref.read(workerDirectChatProvider.notifier).loadConversations(),
                  child: ListView.separated(
                    padding: const EdgeInsets.all(14),
                    itemCount: state.conversations.length,
                    separatorBuilder: (_, _) => const SizedBox(height: 10),
                    itemBuilder: (context, index) {
                      final conv = state.conversations[index];
                      final hasUnread = conv.unreadCount > 0;
                      return Material(
                        color: cani.surface,
                        borderRadius: BorderRadius.circular(12),
                        child: InkWell(
                          borderRadius: BorderRadius.circular(12),
                          onTap: () async {
                            await Navigator.of(context).push(
                              MaterialPageRoute<void>(
                                builder: (_) => WorkerDirectChatThreadScreen(conversation: conv),
                              ),
                            );
                            if (mounted) {
                              ref.read(workerDirectChatProvider.notifier).loadConversations();
                            }
                          },
                          child: Container(
                            padding: const EdgeInsets.all(12),
                            decoration: BoxDecoration(
                              borderRadius: BorderRadius.circular(12),
                              border: Border.all(color: hasUnread ? cani.brand : cani.border),
                            ),
                            child: Row(
                              children: [
                                CircleAvatar(
                                  backgroundColor: cani.brandSoft,
                                  child: Text(
                                    conv.targetUserName.characters.first.toUpperCase(),
                                    style: TextStyle(color: cani.brand, fontWeight: FontWeight.w700),
                                  ),
                                ),
                                const SizedBox(width: 12),
                                Expanded(
                                  child: Column(
                                    crossAxisAlignment: CrossAxisAlignment.start,
                                    children: [
                                      Row(
                                        children: [
                                          Expanded(
                                            child: Text(
                                              conv.targetUserName,
                                              style: TextStyle(
                                                fontSize: 14.5,
                                                fontWeight: FontWeight.w700,
                                                color: cani.textMain,
                                              ),
                                              maxLines: 1,
                                              overflow: TextOverflow.ellipsis,
                                            ),
                                          ),
                                          if (hasUnread)
                                            Container(
                                              padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 2),
                                              decoration: BoxDecoration(
                                                color: cani.danger,
                                                borderRadius: BorderRadius.circular(999),
                                              ),
                                              child: Text(
                                                '+${conv.unreadCount}',
                                                style: const TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.w700),
                                              ),
                                            ),
                                        ],
                                      ),
                                      const SizedBox(height: 3),
                                      Text(
                                        conv.isShift && (conv.shiftCode?.isNotEmpty ?? false)
                                            ? 'Ca: ${conv.shiftCode}'
                                            : 'Trực tiếp 1-1',
                                        style: TextStyle(fontSize: 11.5, color: cani.brand, fontWeight: FontWeight.w600),
                                      ),
                                      const SizedBox(height: 4),
                                      Text(
                                        conv.lastMessagePreview ?? 'Chưa có tin nhắn',
                                        style: TextStyle(
                                          fontSize: 13,
                                          color: hasUnread ? cani.textMain : cani.textMuted,
                                          fontWeight: hasUnread ? FontWeight.w600 : FontWeight.w400,
                                        ),
                                        maxLines: 1,
                                        overflow: TextOverflow.ellipsis,
                                      ),
                                    ],
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      );
                    },
                  ),
                ),
    );
  }
}

