import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/app/cani_tokens.dart';
import 'package:cani/features/direct_chat/providers/worker_direct_chat_provider.dart';
import 'package:cani/features/direct_chat/screens/worker_direct_chat_inbox_screen.dart';

class WorkerDirectChatButton extends ConsumerWidget {
  const WorkerDirectChatButton({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final unreadCount = ref.watch(
      workerDirectChatProvider.select((s) => s.unreadCount),
    );
    final cani = Theme.of(context).cani;
    final hasUnread = unreadCount > 0;
    final badgeText = unreadCount > 99 ? '99+' : '$unreadCount';

    return Tooltip(
      message: 'Tin nhắn với Ban tổ chức',
      child: Material(
        color: Colors.transparent,
        child: InkWell(
          onTap: () {
            Navigator.of(context).push(
              MaterialPageRoute<void>(
                builder: (_) => const WorkerDirectChatInboxScreen(),
              ),
            );
          },
          borderRadius: BorderRadius.circular(999),
          child: Container(
            width: 42,
            height: 42,
            decoration: BoxDecoration(
              shape: BoxShape.circle,
              color: hasUnread ? cani.brandSoft : cani.canvas,
              border: Border.all(
                color: hasUnread ? cani.brand.withValues(alpha: 0.45) : cani.border,
              ),
            ),
            child: Stack(
              clipBehavior: Clip.none,
              alignment: Alignment.center,
              children: [
                Icon(
                  Icons.chat_bubble_outline_rounded,
                  size: 20,
                  color: hasUnread ? cani.brand : cani.textBody,
                ),
                if (hasUnread)
                  Positioned(
                    top: -3,
                    right: -3,
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1.5),
                      constraints: const BoxConstraints(minWidth: 18, minHeight: 18),
                      decoration: BoxDecoration(
                        color: cani.danger,
                        borderRadius: BorderRadius.circular(999),
                        border: Border.all(color: Colors.white, width: 1.5),
                      ),
                      child: Center(
                        child: Text(
                          badgeText,
                          style: const TextStyle(
                            color: Colors.white,
                            fontSize: 10,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ),
                    ),
                  ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

