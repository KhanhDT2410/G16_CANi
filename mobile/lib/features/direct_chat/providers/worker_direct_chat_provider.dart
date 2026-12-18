import 'dart:async';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/storage/worker_session_cache.dart';
import 'package:cani/features/auth/providers/auth_provider.dart';
import 'package:cani/features/direct_chat/data/direct_chat_repository.dart';
import 'package:cani/features/direct_chat/models/direct_chat_models.dart';

class WorkerDirectChatState {
  const WorkerDirectChatState({
    this.conversations = const [],
    this.unreadCount = 0,
    this.isLoading = false,
    this.errorMessage,
  });

  final List<DirectChatConversation> conversations;
  final int unreadCount;
  final bool isLoading;
  final String? errorMessage;

  WorkerDirectChatState copyWith({
    List<DirectChatConversation>? conversations,
    int? unreadCount,
    bool? isLoading,
    String? errorMessage,
    bool clearError = false,
  }) {
    return WorkerDirectChatState(
      conversations: conversations ?? this.conversations,
      unreadCount: unreadCount ?? this.unreadCount,
      isLoading: isLoading ?? this.isLoading,
      errorMessage: clearError ? null : (errorMessage ?? this.errorMessage),
    );
  }
}

final workerDirectChatProvider =
    StateNotifierProvider<WorkerDirectChatNotifier, WorkerDirectChatState>((ref) {
  final repo = ref.watch(directChatRepositoryProvider);
  final cache = ref.watch(workerSessionCacheProvider);
  final authTuple = ref.watch(
    authStateProvider.select((s) => (isAuthenticated: s.isAuthenticated, userId: s.user?.id)),
  );
  final notifier = WorkerDirectChatNotifier(
    repo,
    isAuthenticated: authTuple.isAuthenticated,
    cache: cache,
    userId: authTuple.userId,
  );
  ref.onDispose(notifier.disposePoller);
  return notifier;
});

class WorkerDirectChatNotifier extends StateNotifier<WorkerDirectChatState> {
  WorkerDirectChatNotifier(
    this._repo, {
    required bool isAuthenticated,
    WorkerSessionCache? cache,
    String? userId,
  })  : _cache = cache,
        _userId = userId,
        super(const WorkerDirectChatState()) {
    if (isAuthenticated) {
      unawaited(_hydrateFromCache());
      refreshUnreadCount();
      _timer = Timer.periodic(const Duration(seconds: 12), (_) => refreshUnreadCount());
    }
  }

  final DirectChatRepository _repo;
  final WorkerSessionCache? _cache;
  final String? _userId;
  Timer? _timer;
  bool _hasLoadedFromServer = false;

  void disposePoller() {
    _timer?.cancel();
    _timer = null;
  }

  Future<void> _hydrateFromCache() async {
    final cache = _cache;
    final userId = _userId;
    if (cache == null || userId == null || userId.trim().isEmpty) return;
    final cached = await cache.readConversations(userId);
    if (!mounted || _hasLoadedFromServer || cached == null || state.conversations.isNotEmpty) {
      return;
    }
    final cachedUnread = cached.fold<int>(0, (sum, c) => sum + c.unreadCount);
    state = state.copyWith(
      conversations: cached,
      unreadCount: state.unreadCount > 0 ? state.unreadCount : cachedUnread,
    );
  }

  Future<void> refreshUnreadCount() async {
    try {
      final count = await _repo.fetchUnreadCount();
      if (mounted) {
        state = state.copyWith(unreadCount: count);
      }
    } catch (_) {
      // Giữ nguyên state hiện tại khi mạng chập chờn
    }
  }

  Future<void> loadConversations() async {
    if (!mounted) return;
    state = state.copyWith(isLoading: true, clearError: true);
    try {
      final list = await _repo.fetchMyConversations();
      _hasLoadedFromServer = true;
      final totalUnread = list.fold<int>(0, (sum, c) => sum + c.unreadCount);
      if (mounted) {
        state = state.copyWith(
          conversations: list,
          unreadCount: totalUnread,
          isLoading: false,
          clearError: true,
        );
      }
      final cache = _cache;
      final userId = _userId;
      if (cache != null && userId != null && userId.trim().isNotEmpty) {
        unawaited(cache.saveConversations(userId, list));
      }
    } catch (_) {
      if (mounted) {
        state = state.copyWith(
          isLoading: false,
          errorMessage: state.conversations.isNotEmpty
              ? null
              : 'Không thể tải danh sách tin nhắn. Vui lòng thử lại.',
        );
      }
    }
  }
}

