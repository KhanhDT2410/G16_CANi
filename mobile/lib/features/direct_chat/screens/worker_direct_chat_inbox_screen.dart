import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/app/cani_tokens.dart';
import 'package:cani/features/direct_chat/models/direct_chat_models.dart';
import 'package:cani/features/direct_chat/providers/worker_direct_chat_provider.dart';
import 'package:cani/features/direct_chat/screens/worker_direct_chat_thread_screen.dart';
import 'package:cani/shared/widgets/chat_date_separator.dart';

enum _InboxFilter { all, unread, shift }

class WorkerDirectChatInboxScreen extends ConsumerStatefulWidget {
  const WorkerDirectChatInboxScreen({super.key});

  @override
  ConsumerState<WorkerDirectChatInboxScreen> createState() =>
      _WorkerDirectChatInboxScreenState();
}

class _WorkerDirectChatInboxScreenState
    extends ConsumerState<WorkerDirectChatInboxScreen> {
  final TextEditingController _searchCtrl = TextEditingController();
  _InboxFilter _filter = _InboxFilter.all;
  String _query = '';

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      ref.read(workerDirectChatProvider.notifier).loadConversations();
    });
  }

  @override
  void dispose() {
    _searchCtrl.dispose();
    super.dispose();
  }

  List<DirectChatConversation> _applyFilter(List<DirectChatConversation> source) {
    final normalizedQuery = _query.trim().toLowerCase();
    return source.where((conv) {
      if (_filter == _InboxFilter.unread && conv.unreadCount <= 0) return false;
      if (_filter == _InboxFilter.shift && !conv.isShift) return false;
      if (normalizedQuery.isEmpty) return true;

      final haystack = [
        conv.targetUserName,
        conv.shiftCode ?? '',
        conv.shiftName ?? '',
        conv.lastMessagePreview ?? '',
      ].join(' ').toLowerCase();
      return haystack.contains(normalizedQuery);
    }).toList();
  }

  String _avatarInitial(String name) {
    final trimmed = name.trim();
    if (trimmed.isEmpty) return 'B';
    return trimmed.characters.first.toUpperCase();
  }

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    final state = ref.watch(workerDirectChatProvider);
    final filtered = _applyFilter(state.conversations);
    final unreadConvCount =
        state.conversations.where((c) => c.unreadCount > 0).length;
    final shiftConvCount = state.conversations.where((c) => c.isShift).length;

    return Scaffold(
      backgroundColor: cani.canvas,
      appBar: AppBar(
        backgroundColor: cani.surface,
        elevation: 0.5,
        title: const Text(
          'Tin nhắn với Ban tổ chức',
          style: TextStyle(fontSize: 17, fontWeight: FontWeight.w800),
        ),
      ),
      body: state.isLoading && state.conversations.isEmpty
          ? const Center(child: CircularProgressIndicator())
          : state.errorMessage != null && state.conversations.isEmpty
              ? _buildErrorState(cani, state.errorMessage!)
              : state.conversations.isEmpty
                  ? _buildEmptyInbox(cani)
                  : Column(
                      children: [
                        _buildToolbar(
                          cani,
                          totalCount: state.conversations.length,
                          unreadCount: unreadConvCount,
                          shiftCount: shiftConvCount,
                        ),
                        Divider(height: 1, color: cani.border),
                        Expanded(
                          child: RefreshIndicator(
                            onRefresh: () => ref
                                .read(workerDirectChatProvider.notifier)
                                .loadConversations(),
                            child: filtered.isEmpty
                                ? _buildEmptyFilterState(cani)
                                : ListView.separated(
                                    physics:
                                        const AlwaysScrollableScrollPhysics(),
                                    padding: const EdgeInsets.all(14),
                                    itemCount: filtered.length,
                                    separatorBuilder: (_, _) =>
                                        const SizedBox(height: 10),
                                    itemBuilder: (context, index) =>
                                        _buildConversationTile(
                                      cani,
                                      filtered[index],
                                    ),
                                  ),
                          ),
                        ),
                      ],
                    ),
    );
  }

  Widget _buildToolbar(
    CaniTokens cani, {
    required int totalCount,
    required int unreadCount,
    required int shiftCount,
  }) {
    final chips = <({_InboxFilter value, String label, int count})>[
      (value: _InboxFilter.all, label: 'Tất cả', count: totalCount),
      (value: _InboxFilter.unread, label: 'Chưa đọc', count: unreadCount),
      (value: _InboxFilter.shift, label: 'Theo ca', count: shiftCount),
    ];

    return Container(
      color: cani.surface,
      padding: const EdgeInsets.fromLTRB(14, 10, 14, 10),
      child: Column(
        children: [
          TextField(
            controller: _searchCtrl,
            onChanged: (val) => setState(() => _query = val),
            decoration: InputDecoration(
              hintText: 'Tìm theo tên Ban tổ chức, mã ca hoặc nội dung...',
              hintStyle: TextStyle(fontSize: 13, color: cani.textMuted),
              prefixIcon: Icon(Icons.search_rounded, size: 19, color: cani.textMuted),
              suffixIcon: _query.isNotEmpty
                  ? IconButton(
                      onPressed: () {
                        _searchCtrl.clear();
                        setState(() => _query = '');
                      },
                      icon: Icon(Icons.close_rounded, size: 18, color: cani.textMuted),
                    )
                  : null,
              isDense: true,
              filled: true,
              fillColor: cani.canvas,
              contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
              border: OutlineInputBorder(
                borderRadius: BorderRadius.circular(12),
                borderSide: BorderSide(color: cani.border),
              ),
              enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(12),
                borderSide: BorderSide(color: cani.border),
              ),
            ),
          ),
          const SizedBox(height: 10),
          Row(
            children: chips.map((chip) {
              final selected = _filter == chip.value;
              return Expanded(
                child: Padding(
                  padding: EdgeInsets.only(
                    right: chip.value != _InboxFilter.shift ? 6 : 0,
                  ),
                  child: InkWell(
                    borderRadius: BorderRadius.circular(10),
                    onTap: () => setState(() => _filter = chip.value),
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 7),
                      decoration: BoxDecoration(
                        color: selected ? cani.brand : cani.canvas,
                        borderRadius: BorderRadius.circular(10),
                        border: Border.all(
                          color: selected ? cani.brand : cani.border,
                        ),
                      ),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Flexible(
                            child: Text(
                              chip.label,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                fontSize: 12,
                                fontWeight:
                                    selected ? FontWeight.w800 : FontWeight.w600,
                                color: selected ? Colors.white : cani.textBody,
                              ),
                            ),
                          ),
                          if (chip.count > 0) ...[
                            const SizedBox(width: 4),
                            Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 5,
                                vertical: 1,
                              ),
                              decoration: BoxDecoration(
                                color: selected
                                    ? Colors.white.withValues(alpha: 0.22)
                                    : cani.borderStrong,
                                borderRadius: BorderRadius.circular(999),
                              ),
                              child: Text(
                                '${chip.count}',
                                style: TextStyle(
                                  fontSize: 10,
                                  fontWeight: FontWeight.w800,
                                  color: selected ? Colors.white : cani.textMain,
                                ),
                              ),
                            ),
                          ],
                        ],
                      ),
                    ),
                  ),
                ),
              );
            }).toList(),
          ),
        ],
      ),
    );
  }

  Widget _buildConversationTile(CaniTokens cani, DirectChatConversation conv) {
    final hasUnread = conv.unreadCount > 0;
    final timeStr = ChatDateUtils.formatInboxTimestamp(conv.lastMessageAt);
    final isShift = conv.isShift && (conv.shiftCode?.isNotEmpty ?? false);
    final scopeText = isShift
        ? 'Ca ${conv.shiftCode}${conv.shiftName?.trim().isNotEmpty == true ? ' · ${conv.shiftName!.trim()}' : ''}'
        : 'Trực tiếp 1-1';

    return Material(
      color: cani.surface,
      borderRadius: BorderRadius.circular(14),
      child: InkWell(
        borderRadius: BorderRadius.circular(14),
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
            borderRadius: BorderRadius.circular(14),
            border: Border.all(
              color: hasUnread ? cani.brand.withValues(alpha: 0.65) : cani.border,
              width: hasUnread ? 1.3 : 1,
            ),
          ),
          child: Row(
            children: [
              CircleAvatar(
                radius: 22,
                backgroundColor: hasUnread ? cani.brand : cani.brandSoft,
                child: Text(
                  _avatarInitial(conv.targetUserName),
                  style: TextStyle(
                    color: hasUnread ? Colors.white : cani.brand,
                    fontWeight: FontWeight.w800,
                    fontSize: 16,
                  ),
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
                              fontWeight: FontWeight.w800,
                              color: cani.textMain,
                            ),
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                          ),
                        ),
                        if (timeStr.isNotEmpty) ...[
                          const SizedBox(width: 8),
                          Text(
                            timeStr,
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight:
                                  hasUnread ? FontWeight.w700 : FontWeight.w500,
                              color: hasUnread ? cani.brand : cani.textMuted,
                            ),
                          ),
                        ],
                      ],
                    ),
                    const SizedBox(height: 4),
                    Row(
                      children: [
                        Flexible(
                          child: Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 7,
                              vertical: 2,
                            ),
                            decoration: BoxDecoration(
                              color: isShift ? cani.brandSoft : cani.canvas,
                              borderRadius: BorderRadius.circular(6),
                              border: Border.all(
                                color: isShift
                                    ? cani.brand.withValues(alpha: 0.3)
                                    : cani.border,
                              ),
                            ),
                            child: Text(
                              scopeText,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                fontSize: 11,
                                color: isShift ? cani.brand : cani.textBody,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                          ),
                        ),
                        if (hasUnread) ...[
                          const Spacer(),
                          Container(
                            padding: const EdgeInsets.symmetric(
                              horizontal: 7,
                              vertical: 2,
                            ),
                            decoration: BoxDecoration(
                              color: cani.danger,
                              borderRadius: BorderRadius.circular(999),
                            ),
                            child: Text(
                              conv.unreadCount > 99
                                  ? '99+'
                                  : '+${conv.unreadCount}',
                              style: const TextStyle(
                                color: Colors.white,
                                fontSize: 10.5,
                                fontWeight: FontWeight.w800,
                              ),
                            ),
                          ),
                        ],
                      ],
                    ),
                    const SizedBox(height: 5),
                    Text(
                      conv.lastMessagePreview?.trim().isNotEmpty == true
                          ? conv.lastMessagePreview!.trim()
                          : 'Chưa có tin nhắn',
                      style: TextStyle(
                        fontSize: 13,
                        color: hasUnread ? cani.textMain : cani.textMuted,
                        fontWeight:
                            hasUnread ? FontWeight.w600 : FontWeight.w400,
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
  }

  Widget _buildErrorState(CaniTokens cani, String error) {
    return RefreshIndicator(
      onRefresh: () =>
          ref.read(workerDirectChatProvider.notifier).loadConversations(),
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.all(28),
        children: [
          const SizedBox(height: 48),
          Icon(Icons.cloud_off_rounded, size: 48, color: cani.danger),
          const SizedBox(height: 12),
          Text(
            'Không thể tải danh sách tin nhắn',
            textAlign: TextAlign.center,
            style: TextStyle(
              fontSize: 16,
              fontWeight: FontWeight.w800,
              color: cani.textMain,
            ),
          ),
          const SizedBox(height: 6),
          Text(
            error,
            textAlign: TextAlign.center,
            style: TextStyle(fontSize: 13, color: cani.textMuted),
          ),
          const SizedBox(height: 16),
          Center(
            child: FilledButton.icon(
              onPressed: () =>
                  ref.read(workerDirectChatProvider.notifier).loadConversations(),
              icon: const Icon(Icons.refresh_rounded, size: 17),
              label: const Text('Thử lại'),
              style: FilledButton.styleFrom(backgroundColor: cani.brand),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildEmptyInbox(CaniTokens cani) {
    return RefreshIndicator(
      onRefresh: () =>
          ref.read(workerDirectChatProvider.notifier).loadConversations(),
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
                    Container(
                      width: 68,
                      height: 68,
                      decoration: BoxDecoration(
                        color: cani.brandSoft,
                        shape: BoxShape.circle,
                      ),
                      child: Icon(
                        Icons.chat_bubble_outline_rounded,
                        size: 32,
                        color: cani.brand,
                      ),
                    ),
                    const SizedBox(height: 14),
                    Text(
                      'Chưa có cuộc trò chuyện nào',
                      style: TextStyle(
                        fontSize: 15.5,
                        fontWeight: FontWeight.w800,
                        color: cani.textMain,
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      'Tin nhắn trực tiếp hoặc trao đổi theo ca làm việc với Ban tổ chức sẽ hiển thị tại đây.',
                      textAlign: TextAlign.center,
                      style: TextStyle(
                        fontSize: 13,
                        color: cani.textMuted,
                        height: 1.4,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildEmptyFilterState(CaniTokens cani) {
    return ListView(
      physics: const AlwaysScrollableScrollPhysics(),
      padding: const EdgeInsets.all(28),
      children: [
        const SizedBox(height: 36),
        Icon(Icons.search_off_rounded, size: 42, color: cani.textMuted),
        const SizedBox(height: 12),
        Text(
          'Không tìm thấy cuộc trò chuyện phù hợp',
          textAlign: TextAlign.center,
          style: TextStyle(
            fontSize: 15,
            fontWeight: FontWeight.w800,
            color: cani.textMain,
          ),
        ),
        const SizedBox(height: 12),
        Center(
          child: TextButton.icon(
            onPressed: () {
              _searchCtrl.clear();
              setState(() {
                _query = '';
                _filter = _InboxFilter.all;
              });
            },
            icon: const Icon(Icons.restart_alt_rounded, size: 17),
            label: const Text('Xem tất cả tin nhắn'),
          ),
        ),
      ],
    );
  }
}
