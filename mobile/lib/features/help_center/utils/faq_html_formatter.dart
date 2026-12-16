import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

/// Tiện ích chuyển đổi nội dung HTML (từ Rich Text Editor hoặc copy web) sang
/// văn bản thuần hoặc TextSpan sạch để hiển thị gọn gàng trên Mobile.
class FaqHtmlFormatter {
  FaqHtmlFormatter._();

  static final RegExp _scriptStyleRegex = RegExp(
    r'<(script|style)\b[^>]*>[\s\S]*?<\/\1>',
    caseSensitive: false,
  );
  static final RegExp _tokenRegex = RegExp(r'<[^>]+>');
  static final RegExp _numericEntityRegex = RegExp(r'&#(x?[0-9a-fA-F]+);');
  static final RegExp _hrefRegex = RegExp(
    r'''href\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))''',
    caseSensitive: false,
  );
  static final RegExp _multiNewlineRegex = RegExp(r'\n{3,}');

  static const Map<String, String> _namedEntities = {
    '&nbsp;': ' ',
    '&amp;': '&',
    '&lt;': '<',
    '&gt;': '>',
    '&quot;': '"',
    '&#39;': "'",
    '&apos;': "'",
    '&ndash;': '–',
    '&mdash;': '—',
    '&hellip;': '…',
    '&laquo;': '«',
    '&raquo;': '»',
  };

  /// Giải mã các HTML entity phổ biến (&quot;, &nbsp;, &#123;, ...).
  static String decodeHtmlEntities(String input) {
    if (input.isEmpty) return '';
    var result = input;
    _namedEntities.forEach((entity, char) {
      result = result.replaceAll(entity, char);
    });
    result = result.replaceAllMapped(_numericEntityRegex, (match) {
      final raw = match.group(1) ?? '';
      final codePoint = raw.startsWith('x') || raw.startsWith('X')
          ? int.tryParse(raw.substring(1), radix: 16)
          : int.tryParse(raw);
      if (codePoint == null || codePoint <= 0 || codePoint > 0x10FFFF) {
        return match.group(0) ?? '';
      }
      return String.fromCharCode(codePoint);
    });
    return result;
  }

  /// Loại bỏ toàn bộ thẻ HTML, giữ lại xuống dòng tự nhiên cho đoạn/danh sách.
  static String stripHtmlToPlainText(String rawHtml) {
    if (rawHtml.trim().isEmpty) return '';
    var text = rawHtml.replaceAll(_scriptStyleRegex, '');
    text = text
        .replaceAll(RegExp(r'<br\s*/?>', caseSensitive: false), '\n')
        .replaceAll(RegExp(r'<li\b[^>]*>', caseSensitive: false), '\n• ')
        .replaceAll(
          RegExp(
            r'</(p|div|li|h[1-6]|blockquote|tr|section|article|ul|ol)>',
            caseSensitive: false,
          ),
          '\n',
        );
    text = text.replaceAll(_tokenRegex, '');
    text = decodeHtmlEntities(text);
    text = text
        .split('\n')
        .map((line) => line.replaceAll(RegExp(r'[ \t]{2,}'), ' ').trim())
        .join('\n')
        .replaceAll(_multiNewlineRegex, '\n\n')
        .trim();
    return text;
  }

  /// Chuyển chuỗi HTML thành danh sách TextSpan giữ lại in đậm, in nghiêng, gạch chân và liên kết.
  static List<TextSpan> parseToSpans(
    String rawHtml, {
    required TextStyle baseStyle,
    required Color linkColor,
    void Function(String url)? onLinkTap,
    List<TapGestureRecognizer>? recognizersCollector,
  }) {
    final cleaned = rawHtml.replaceAll(_scriptStyleRegex, '');
    final spans = <TextSpan>[];

    var boldDepth = 0;
    var italicDepth = 0;
    var underlineDepth = 0;
    String? activeLinkUrl;
    var lastIndex = 0;

    void pushText(String rawSegment) {
      if (rawSegment.isEmpty) return;
      final normalized = decodeHtmlEntities(
        rawSegment.replaceAll(RegExp(r'[\r\n\t]+'), ' ').replaceAll(RegExp(r' {2,}'), ' '),
      );
      if (normalized.isEmpty) return;

      final link = activeLinkUrl;
      TapGestureRecognizer? recognizer;
      if (link != null && link.isNotEmpty) {
        recognizer = TapGestureRecognizer()
          ..onTap = () {
            if (onLinkTap != null) {
              onLinkTap(link);
            } else {
              _launchExternalUrl(link);
            }
          };
        recognizersCollector?.add(recognizer);
      }

      spans.add(
        TextSpan(
          text: normalized,
          recognizer: recognizer,
          style: baseStyle.copyWith(
            fontWeight: boldDepth > 0 ? FontWeight.w700 : baseStyle.fontWeight,
            fontStyle: italicDepth > 0 ? FontStyle.italic : baseStyle.fontStyle,
            color: link != null ? linkColor : baseStyle.color,
            decoration: link != null || underlineDepth > 0
                ? TextDecoration.underline
                : baseStyle.decoration,
          ),
        ),
      );
    }

    void pushBreak({bool doubleBreak = false}) {
      if (spans.isEmpty) return;
      final existing = spans.last.text ?? '';
      if (doubleBreak) {
        if (!existing.endsWith('\n\n')) {
          spans.add(TextSpan(text: existing.endsWith('\n') ? '\n' : '\n\n', style: baseStyle));
        }
      } else if (!existing.endsWith('\n')) {
        spans.add(TextSpan(text: '\n', style: baseStyle));
      }
    }

    for (final match in _tokenRegex.allMatches(cleaned)) {
      if (match.start > lastIndex) {
        pushText(cleaned.substring(lastIndex, match.start));
      }
      lastIndex = match.end;

      final fullTag = match.group(0) ?? '';
      final inner = fullTag.substring(1, fullTag.length - 1).trim();
      if (inner.isEmpty || inner.startsWith('!')) continue;

      final isClosing = inner.startsWith('/');
      final withoutSlash = (isClosing ? inner.substring(1) : inner).trim();
      final tagName = withoutSlash.split(RegExp(r'[\s/]')).first.toLowerCase();

      switch (tagName) {
        case 'br':
          pushBreak();
          break;
        case 'p':
        case 'div':
        case 'section':
        case 'article':
        case 'blockquote':
        case 'h1':
        case 'h2':
        case 'h3':
        case 'h4':
        case 'h5':
        case 'h6':
          if (tagName.startsWith('h')) {
            boldDepth = isClosing ? (boldDepth > 0 ? boldDepth - 1 : 0) : boldDepth + 1;
          }
          if (isClosing) {
            pushBreak(doubleBreak: true);
          } else {
            pushBreak();
          }
          break;
        case 'li':
          if (!isClosing) {
            pushBreak();
            spans.add(TextSpan(text: '• ', style: baseStyle.copyWith(fontWeight: FontWeight.w700)));
          } else {
            pushBreak();
          }
          break;
        case 'ul':
        case 'ol':
          pushBreak(doubleBreak: isClosing);
          break;
        case 'b':
        case 'strong':
          boldDepth = isClosing ? (boldDepth > 0 ? boldDepth - 1 : 0) : boldDepth + 1;
          break;
        case 'i':
        case 'em':
          italicDepth = isClosing ? (italicDepth > 0 ? italicDepth - 1 : 0) : italicDepth + 1;
          break;
        case 'u':
          underlineDepth = isClosing ? (underlineDepth > 0 ? underlineDepth - 1 : 0) : underlineDepth + 1;
          break;
        case 'a':
          if (isClosing) {
            activeLinkUrl = null;
          } else {
            final hrefMatch = _hrefRegex.firstMatch(fullTag);
            final rawUrl = hrefMatch?.group(1) ?? hrefMatch?.group(2) ?? hrefMatch?.group(3);
            if (rawUrl != null &&
                (rawUrl.startsWith('http://') || rawUrl.startsWith('https://'))) {
              activeLinkUrl = rawUrl;
            }
          }
          break;
        default:
          break;
      }
    }

    if (lastIndex < cleaned.length) {
      pushText(cleaned.substring(lastIndex));
    }

    // Dọn khoảng trắng đầu/cuối thừa
    while (spans.isNotEmpty && (spans.first.text ?? '').trim().isEmpty) {
      spans.removeAt(0);
    }
    while (spans.isNotEmpty && (spans.last.text ?? '').trim().isEmpty) {
      spans.removeLast();
    }

    return spans;
  }

  static Future<void> _launchExternalUrl(String url) async {
    final uri = Uri.tryParse(url);
    if (uri == null) return;
    if (await canLaunchUrl(uri)) {
      await launchUrl(uri, mode: LaunchMode.externalApplication);
    }
  }
}

/// Widget hiển thị nội dung FAQ đã làm sạch HTML và hỗ trợ định dạng cơ bản + bấm link.
class FaqRichHtmlText extends StatefulWidget {
  final String html;
  final TextStyle style;
  final Color linkColor;
  final void Function(String url)? onLinkTap;

  const FaqRichHtmlText({
    super.key,
    required this.html,
    required this.style,
    this.linkColor = const Color(0xFF0066FF),
    this.onLinkTap,
  });

  @override
  State<FaqRichHtmlText> createState() => _FaqRichHtmlTextState();
}

class _FaqRichHtmlTextState extends State<FaqRichHtmlText> {
  final List<TapGestureRecognizer> _recognizers = [];

  void _disposeRecognizers() {
    for (final recognizer in _recognizers) {
      recognizer.dispose();
    }
    _recognizers.clear();
  }

  @override
  void dispose() {
    _disposeRecognizers();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    _disposeRecognizers();
    final spans = FaqHtmlFormatter.parseToSpans(
      widget.html,
      baseStyle: widget.style,
      linkColor: widget.linkColor,
      onLinkTap: widget.onLinkTap,
      recognizersCollector: _recognizers,
    );

    if (spans.isEmpty) {
      return Text(
        FaqHtmlFormatter.stripHtmlToPlainText(widget.html),
        style: widget.style,
      );
    }

    return Text.rich(
      TextSpan(style: widget.style, children: spans),
    );
  }
}
