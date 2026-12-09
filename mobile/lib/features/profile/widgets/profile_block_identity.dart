// CANi · tab "Tài khoản" — Block 1 · Identity Header.
// avatarUrl thật, fallback initials; name / email / role chip. Màu: profileX.

import 'package:flutter/material.dart';

import 'package:cani/core/constants/api_constants.dart';
import 'package:cani/features/auth/models/user_dto.dart';
import 'package:cani/features/profile/widgets/profile_states.dart';
import 'package:cani/features/profile/widgets/profile_tokens.dart';

class ProfileIdentityHeader extends StatefulWidget {
  const ProfileIdentityHeader({
    required this.user,
    this.onAvatarTap,
    this.isUploadingAvatar = false,
    super.key,
  });

  final UserDto? user;
  final VoidCallback? onAvatarTap;
  final bool isUploadingAvatar;

  @override
  State<ProfileIdentityHeader> createState() => _ProfileIdentityHeaderState();
}

class _ProfileIdentityHeaderState extends State<ProfileIdentityHeader> {
  bool _showEmail = false;

  String _roleDisplayLabel(String role) {
    return switch (role.toUpperCase()) {
      'WORKER' => 'Nhân sự',
      'EVENT_ORGANIZER' => 'Ban tổ chức',
      'ADMIN' => 'Quản trị viên',
      'CUSTOMER_CARE' => 'Chăm sóc khách hàng',
      _ => role,
    };
  }

  String _maskEmail(String email) {
    if (email.isEmpty) return '';
    final parts = email.split('@');
    if (parts.length != 2) return email;
    final name = parts[0];
    final domain = parts[1];
    if (name.length <= 4) {
      return '${name[0]}***@$domain';
    }
    final prefix = name.substring(0, 3);
    final suffix = name.substring(name.length - 1);
    return '$prefix****$suffix@$domain';
  }

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).profileX;
    final user = widget.user;

    return BlockCard(
      child: user == null
          ? BlockSkeleton(rows: 2)
          : Row(
              children: [
                _buildAvatar(context, user, t),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Expanded(
                            child: Text(
                              user.fullName,
                              style: Theme.of(context)
                                  .textTheme
                                  .titleMedium
                                  ?.copyWith(color: t.text, fontWeight: FontWeight.bold),
                            ),
                          ),
                          if (user.role.isNotEmpty) ...[
                            const SizedBox(width: 6),
                            Container(
                              padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                              decoration: BoxDecoration(
                                color: t.accentSoft,
                                borderRadius: BorderRadius.circular(99),
                              ),
                              child: Text(
                                _roleDisplayLabel(user.role),
                                style: Theme.of(context).textTheme.labelSmall?.copyWith(
                                      color: t.accentDeep,
                                      fontWeight: FontWeight.w700,
                                    ),
                              ),
                            ),
                          ],
                        ],
                      ),
                      const SizedBox(height: 4),
                      Row(
                        children: [
                          Flexible(
                            child: Text(
                              _showEmail ? user.email : _maskEmail(user.email),
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: Theme.of(context).textTheme.bodySmall?.copyWith(color: t.muted),
                            ),
                          ),
                          const SizedBox(width: 6),
                          InkWell(
                            onTap: () => setState(() => _showEmail = !_showEmail),
                            borderRadius: BorderRadius.circular(12),
                            child: Padding(
                              padding: const EdgeInsets.all(2),
                              child: Icon(
                                _showEmail ? Icons.visibility_off_outlined : Icons.visibility_outlined,
                                size: 14,
                                color: t.muted,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
              ],
            ),
    );
  }

  Widget _buildAvatar(BuildContext context, UserDto user, ProfileThemeTokens t) {
    final resolvedUrl = _resolveAvatarUrl(user.avatarUrl);
    final initials = Text(
      _initials(user.fullName),
      style: Theme.of(context)
          .textTheme
          .titleMedium
          ?.copyWith(color: t.accentDeep, fontWeight: FontWeight.bold),
    );

    return GestureDetector(
      onTap: widget.isUploadingAvatar ? null : widget.onAvatarTap,
      child: Stack(
        clipBehavior: Clip.none,
        children: [
          CircleAvatar(
            radius: 28,
            backgroundColor: t.accentSoft,
            child: widget.isUploadingAvatar
                ? SizedBox(
                    width: 22,
                    height: 22,
                    child: CircularProgressIndicator(strokeWidth: 2, color: t.accentDeep),
                  )
                : (resolvedUrl == null
                    ? initials
                    : ClipOval(
                        child: Image.network(
                          resolvedUrl,
                          width: 56,
                          height: 56,
                          fit: BoxFit.cover,
                          errorBuilder: (_, _, _) => Center(child: initials),
                        ),
                      )),
          ),
          if (widget.onAvatarTap != null)
            Positioned(
              right: -2,
              bottom: -2,
              child: Container(
                padding: const EdgeInsets.all(4),
                decoration: BoxDecoration(
                  color: t.accent,
                  shape: BoxShape.circle,
                  border: Border.all(color: t.surface, width: 1.5),
                ),
                child: const Icon(Icons.camera_alt_rounded, size: 12, color: Colors.white),
              ),
            ),
        ],
      ),
    );
  }

  String? _resolveAvatarUrl(String? rawUrl) {
    if (rawUrl == null) return null;
    final trimmed = rawUrl.trim();
    if (trimmed.isEmpty) return null;
    if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
      return trimmed;
    }
    final normalized = trimmed.startsWith('/') ? trimmed : '/$trimmed';
    return '${ApiConstants.baseUrl}$normalized';
  }

  String _initials(String name) {
    final parts = name.trim().split(RegExp(r'\s+'));
    return parts.isNotEmpty && parts.first.isNotEmpty ? parts.first[0].toUpperCase() : '?';
  }
}
