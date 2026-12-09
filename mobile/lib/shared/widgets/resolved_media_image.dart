import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/constants/api_constants.dart';
import 'package:cani/core/network/signed_media_service.dart';

/// Widget hiển thị ảnh hỗ trợ cả URL công khai (Cloudinary/http), đường dẫn nội bộ (/api/...),
/// dữ liệu cũ Base64, và tham chiếu Private Bucket (priv:evidence/...) qua Signed URL.
class ResolvedMediaImage extends ConsumerStatefulWidget {
  const ResolvedMediaImage({
    required this.rawPath,
    this.fit = BoxFit.cover,
    this.height,
    this.width,
    this.errorText = 'Không thể tải ảnh chứng từ',
    this.errorBuilder,
    super.key,
  });

  final String rawPath;
  final BoxFit fit;
  final double? height;
  final double? width;
  final String? errorText;
  final WidgetBuilder? errorBuilder;

  @override
  ConsumerState<ResolvedMediaImage> createState() => _ResolvedMediaImageState();
}

class _ResolvedMediaImageState extends ConsumerState<ResolvedMediaImage> {
  Future<String>? _signedFuture;

  @override
  void initState() {
    super.initState();
    _initFutureIfPrivate();
  }

  @override
  void didUpdateWidget(covariant ResolvedMediaImage oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.rawPath != widget.rawPath) {
      _initFutureIfPrivate();
    }
  }

  void _initFutureIfPrivate() {
    final trimmed = widget.rawPath.trim();
    if (SignedMediaService.isPrivateRef(trimmed)) {
      _signedFuture = ref.read(signedMediaServiceProvider).getSignedUrl(trimmed);
    } else {
      _signedFuture = null;
    }
  }

  @override
  Widget build(BuildContext context) {
    final trimmed = widget.rawPath.trim();

    if (SignedMediaService.isPrivateRef(trimmed)) {
      final cached = ref.read(signedMediaServiceProvider).getCached(trimmed);
      if (cached != null && cached.isNotEmpty) {
        return _networkImage(cached);
      }
      return FutureBuilder<String>(
        future: _signedFuture,
        builder: (ctx, snapshot) {
          if (snapshot.connectionState == ConnectionState.waiting) {
            return _loadingBox();
          }
          final url = snapshot.data ?? '';
          if (snapshot.hasError || url.isEmpty) {
            return _buildError(ctx);
          }
          return _networkImage(url);
        },
      );
    }

    if (trimmed.startsWith('data:image/')) {
      final commaIdx = trimmed.indexOf(',');
      if (commaIdx != -1) {
        try {
          final base64Str = trimmed.substring(commaIdx + 1).replaceAll(RegExp(r'\s+'), '');
          final Uint8List bytes = base64Decode(base64Str);
          return Image.memory(
            bytes,
            height: widget.height,
            width: widget.width,
            fit: widget.fit,
            errorBuilder: (ctx, _, _) => _buildError(ctx),
          );
        } catch (_) {
          return Builder(builder: _buildError);
        }
      }
    }

    String fullUrl;
    if (trimmed.startsWith('http://localhost:') || trimmed.startsWith('http://127.0.0.1:')) {
      final parsed = Uri.tryParse(trimmed);
      fullUrl = parsed != null
          ? '${ApiConstants.baseUrl}${parsed.path}${parsed.hasQuery ? '?${parsed.query}' : ''}'
          : trimmed;
    } else if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
      fullUrl = trimmed;
    } else {
      final normalizedPath = trimmed.startsWith('/') ? trimmed : '/$trimmed';
      fullUrl = '${ApiConstants.baseUrl}$normalizedPath';
    }

    return _networkImage(fullUrl);
  }

  Widget _networkImage(String url) {
    return Image.network(
      url,
      height: widget.height,
      width: widget.width,
      fit: widget.fit,
      errorBuilder: (ctx, _, _) => _buildError(ctx),
    );
  }

  Widget _loadingBox() {
    return Container(
      height: widget.height ?? 64,
      width: widget.width ?? double.infinity,
      decoration: BoxDecoration(
        color: const Color(0xFFF1F5F9),
        borderRadius: BorderRadius.circular(10),
      ),
      child: const Center(
        child: SizedBox(
          width: 18,
          height: 18,
          child: CircularProgressIndicator(strokeWidth: 2),
        ),
      ),
    );
  }

  Widget _buildError(BuildContext ctx) {
    if (widget.errorBuilder != null) {
      return widget.errorBuilder!(ctx);
    }
    return Container(
      height: widget.height ?? 64,
      width: widget.width ?? double.infinity,
      decoration: BoxDecoration(
        color: const Color(0xFFF1F5F9),
        borderRadius: BorderRadius.circular(10),
      ),
      child: Center(
        child: widget.errorText == null
            ? const Icon(Icons.broken_image_outlined, size: 20, color: Color(0xFF94A3B8))
            : Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const Icon(Icons.image_not_supported_outlined, size: 18, color: Color(0xFF64748B)),
                    const SizedBox(width: 8),
                    Flexible(
                      child: Text(
                        widget.errorText!,
                        style: const TextStyle(
                          fontSize: 12,
                          color: Color(0xFF64748B),
                          fontWeight: FontWeight.w500,
                        ),
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                  ],
                ),
              ),
      ),
    );
  }
}
