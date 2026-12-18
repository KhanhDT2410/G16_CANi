import 'package:flutter/material.dart';

import 'package:cani/app/cani_tokens.dart';

/// Phân loại sắc thái thông báo cuối màn hình của CANi.
enum CaniNoticeTone {
  success,
  error,
  warning,
  info,
}

/// Thông báo nổi dùng chung toàn app theo theme sáng/tối.
/// Có nền & viền tint nhẹ theo trạng thái, kích thước dễ đọc trên điện thoại
/// và hỗ trợ vuốt xuống nhạy ngay trên thẻ mà không cản thao tác cuộn trang.
class CaniSnackBar {
  CaniSnackBar._();

  static void show(
    BuildContext context, {
    required String message,
    CaniNoticeTone tone = CaniNoticeTone.info,
    IconData? icon,
    String? actionLabel,
    VoidCallback? onAction,
    Duration duration = const Duration(seconds: 3),
    double bottomOffset = 16.0,
    ScaffoldMessengerState? messenger,
  }) {
    final targetMessenger = messenger ?? ScaffoldMessenger.maybeOf(context);
    if (targetMessenger == null) return;

    targetMessenger
      ..removeCurrentSnackBar()
      ..showSnackBar(
        build(
          context,
          message: message,
          tone: tone,
          icon: icon,
          actionLabel: actionLabel,
          onAction: onAction,
          duration: duration,
          bottomOffset: bottomOffset,
          messenger: targetMessenger,
        ),
      );
  }

  static SnackBar build(
    BuildContext context, {
    required String message,
    CaniNoticeTone tone = CaniNoticeTone.info,
    IconData? icon,
    String? actionLabel,
    VoidCallback? onAction,
    Duration duration = const Duration(seconds: 3),
    double bottomOffset = 16.0,
    ScaffoldMessengerState? messenger,
  }) {
    final theme = Theme.of(context);
    final cani = theme.cani;
    final isDark = theme.brightness == Brightness.dark;
    final meta = _resolveMeta(tone, cani, isDark, overrideIcon: icon);
    final targetMessenger = messenger ?? ScaffoldMessenger.maybeOf(context);

    return SnackBar(
      behavior: SnackBarBehavior.floating,
      dismissDirection: DismissDirection.none,
      backgroundColor: Colors.transparent,
      elevation: 0,
      padding: EdgeInsets.zero,
      margin: EdgeInsets.fromLTRB(14, 0, 14, bottomOffset),
      duration: duration,
      content: _SwipeableNoticeCard(
        message: message,
        meta: meta,
        cani: cani,
        isDark: isDark,
        actionLabel: actionLabel,
        onDismiss: () {
          (targetMessenger ?? ScaffoldMessenger.maybeOf(context))
              ?.hideCurrentSnackBar();
        },
        onAction: onAction == null
            ? null
            : () {
                (targetMessenger ?? ScaffoldMessenger.maybeOf(context))
                    ?.hideCurrentSnackBar();
                onAction();
              },
      ),
    );
  }

  static _NoticePalette _resolveMeta(
    CaniNoticeTone tone,
    CaniTokens cani,
    bool isDark, {
    IconData? overrideIcon,
  }) {
    return switch (tone) {
      CaniNoticeTone.success => _NoticePalette(
          icon: overrideIcon ?? Icons.check_circle_rounded,
          iconColor: isDark ? const Color(0xFF4ADE80) : const Color(0xFF059669),
          iconBg: isDark
              ? const Color(0xFF22C55E).withValues(alpha: 0.22)
              : const Color(0xFFD1FAE5),
          background: isDark
              ? Color.alphaBlend(
                  const Color(0xFF10B981).withValues(alpha: 0.18),
                  cani.surface,
                )
              : cani.successBg,
          border: isDark
              ? const Color(0xFF22C55E).withValues(alpha: 0.45)
              : const Color(0xFF86EFAC),
        ),
      CaniNoticeTone.error => _NoticePalette(
          icon: overrideIcon ?? Icons.error_rounded,
          iconColor: isDark ? const Color(0xFFF87171) : const Color(0xFFDC2626),
          iconBg: isDark
              ? const Color(0xFFEF4444).withValues(alpha: 0.22)
              : const Color(0xFFFEE2E2),
          background: isDark
              ? Color.alphaBlend(
                  const Color(0xFFEF4444).withValues(alpha: 0.18),
                  cani.surface,
                )
              : cani.dangerBg,
          border: isDark
              ? const Color(0xFFEF4444).withValues(alpha: 0.48)
              : const Color(0xFFFCA5A5),
        ),
      CaniNoticeTone.warning => _NoticePalette(
          icon: overrideIcon ?? Icons.warning_amber_rounded,
          iconColor: isDark ? const Color(0xFFFBBF24) : const Color(0xFFD97706),
          iconBg: isDark
              ? const Color(0xFFF59E0B).withValues(alpha: 0.22)
              : const Color(0xFFFEF3C7),
          background: isDark
              ? Color.alphaBlend(
                  const Color(0xFFF59E0B).withValues(alpha: 0.16),
                  cani.surface,
                )
              : cani.warningBg,
          border: isDark
              ? const Color(0xFFF59E0B).withValues(alpha: 0.45)
              : const Color(0xFFFCD34D),
        ),
      CaniNoticeTone.info => _NoticePalette(
          icon: overrideIcon ?? Icons.info_rounded,
          iconColor: isDark ? cani.brand : cani.brandHover,
          iconBg: isDark
              ? cani.brand.withValues(alpha: 0.22)
              : const Color(0xFFDBEAFE),
          background: isDark
              ? Color.alphaBlend(
                  cani.brand.withValues(alpha: 0.18),
                  cani.surface,
                )
              : cani.brandSoft,
          border: isDark
              ? cani.brand.withValues(alpha: 0.45)
              : const Color(0xFF93C5FD),
        ),
    };
  }
}

class _NoticePalette {
  const _NoticePalette({
    required this.icon,
    required this.iconColor,
    required this.iconBg,
    required this.background,
    required this.border,
  });

  final IconData icon;
  final Color iconColor;
  final Color iconBg;
  final Color background;
  final Color border;
}

class _SwipeableNoticeCard extends StatefulWidget {
  const _SwipeableNoticeCard({
    required this.message,
    required this.meta,
    required this.cani,
    required this.isDark,
    required this.onDismiss,
    this.actionLabel,
    this.onAction,
  });

  final String message;
  final _NoticePalette meta;
  final CaniTokens cani;
  final bool isDark;
  final VoidCallback onDismiss;
  final String? actionLabel;
  final VoidCallback? onAction;

  @override
  State<_SwipeableNoticeCard> createState() => _SwipeableNoticeCardState();
}

class _SwipeableNoticeCardState extends State<_SwipeableNoticeCard> {
  static const double _dismissDistance = 14.0;
  static const double _dismissVelocity = 150.0;

  double _dragOffsetY = 0.0;
  bool _dismissTriggered = false;

  void _handleDragUpdate(DragUpdateDetails details) {
    if (_dismissTriggered) return;
    final nextY = (_dragOffsetY + details.delta.dy).clamp(0.0, 56.0);
    if (nextY >= _dismissDistance) {
      _dismissTriggered = true;
      setState(() => _dragOffsetY = nextY);
      widget.onDismiss();
      return;
    }
    setState(() => _dragOffsetY = nextY);
  }

  void _handleDragEnd(DragEndDetails details) {
    if (_dismissTriggered) return;
    final velocity = details.primaryVelocity ?? 0.0;
    if (velocity >= _dismissVelocity || _dragOffsetY >= 10.0) {
      _dismissTriggered = true;
      widget.onDismiss();
      return;
    }
    if (_dragOffsetY != 0.0) {
      setState(() => _dragOffsetY = 0.0);
    }
  }

  void _handleDragCancel() {
    if (!_dismissTriggered && _dragOffsetY != 0.0) {
      setState(() => _dragOffsetY = 0.0);
    }
  }

  @override
  Widget build(BuildContext context) {
    final opacity = (1.0 - (_dragOffsetY / 72.0)).clamp(0.35, 1.0);

    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onVerticalDragUpdate: _handleDragUpdate,
      onVerticalDragEnd: _handleDragEnd,
      onVerticalDragCancel: _handleDragCancel,
      child: Opacity(
        opacity: opacity,
        child: Transform.translate(
          offset: Offset(0, _dragOffsetY),
          child: Container(
            padding: const EdgeInsets.fromLTRB(14, 7, 14, 13),
            decoration: BoxDecoration(
              color: widget.meta.background,
              borderRadius: BorderRadius.circular(14),
              border: Border.all(color: widget.meta.border, width: 1.1),
              boxShadow: [
                BoxShadow(
                  color: Colors.black.withValues(alpha: widget.isDark ? 0.34 : 0.1),
                  blurRadius: 14,
                  offset: const Offset(0, 5),
                ),
              ],
            ),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Container(
                  width: 32,
                  height: 3.5,
                  margin: const EdgeInsets.only(bottom: 8),
                  decoration: BoxDecoration(
                    color: widget.meta.border.withValues(
                      alpha: widget.isDark ? 0.85 : 0.95,
                    ),
                    borderRadius: BorderRadius.circular(999),
                  ),
                ),
                Row(
                  children: [
                    Container(
                      width: 34,
                      height: 34,
                      decoration: BoxDecoration(
                        color: widget.meta.iconBg,
                        borderRadius: BorderRadius.circular(10),
                      ),
                      child: Icon(
                        widget.meta.icon,
                        size: 20,
                        color: widget.meta.iconColor,
                      ),
                    ),
                    const SizedBox(width: 11),
                    Expanded(
                      child: Text(
                        widget.message,
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 13.5,
                          fontWeight: FontWeight.w600,
                          color: widget.cani.textMain,
                          height: 1.38,
                        ),
                      ),
                    ),
                    if (widget.actionLabel != null && widget.onAction != null) ...[
                      const SizedBox(width: 10),
                      TextButton(
                        onPressed: widget.onAction,
                        style: TextButton.styleFrom(
                          foregroundColor: widget.meta.iconColor,
                          backgroundColor: widget.isDark
                              ? widget.cani.surface
                              : Colors.white.withValues(alpha: 0.9),
                          side: BorderSide(
                            color: widget.meta.iconColor.withValues(alpha: 0.35),
                          ),
                          padding: const EdgeInsets.symmetric(
                            horizontal: 11,
                            vertical: 7,
                          ),
                          minimumSize: Size.zero,
                          tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(9),
                          ),
                        ),
                        child: Text(
                          widget.actionLabel!,
                          maxLines: 1,
                          style: TextStyle(
                            fontSize: 12.2,
                            fontWeight: FontWeight.w800,
                            color: widget.meta.iconColor,
                          ),
                        ),
                      ),
                    ],
                  ],
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
