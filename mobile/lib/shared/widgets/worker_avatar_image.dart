import 'package:flutter/material.dart';

import 'package:cani/core/constants/api_constants.dart';

class WorkerAvatarImage extends StatelessWidget {
  const WorkerAvatarImage({
    super.key,
    required this.avatarUrl,
    required this.size,
    required this.fallback,
  });

  final String? avatarUrl;
  final double size;
  final Widget fallback;

  @override
  Widget build(BuildContext context) {
    final raw = avatarUrl?.trim();
    if (raw == null || raw.isEmpty) return fallback;
    final reference = Uri.tryParse(raw);
    if (reference == null) return fallback;
    final uri = Uri.parse(ApiConstants.baseUrl).resolveUri(reference);
    if (uri.scheme != 'https' && uri.scheme != 'http') {
      return fallback;
    }

    return ClipOval(
      child: Image.network(
        uri.toString(),
        width: size,
        height: size,
        fit: BoxFit.cover,
        frameBuilder: (_, image, frame, loaded) =>
            loaded || frame != null ? image : fallback,
        errorBuilder: (_, _, _) => fallback,
      ),
    );
  }
}
