import 'dart:typed_data';
import 'package:flutter/material.dart';
import 'package:cani/app/cani_tokens.dart';
import '../../ekyc/screens/card_scanner_screen.dart';
import '../data/proposal_repository.dart';
import '../models/dispute_models.dart';

/// Bottom sheet cho phép Worker gửi kháng nghị lên Quản trị viên (UC-101, BR-54).
Future<bool?> showEscalateDisputeSheet(
  BuildContext context, {
  required ProposalRepository repository,
  required WorkerDisputeItem item,
}) {
  return showModalBottomSheet<bool>(
    context: context,
    isScrollControlled: true,
    backgroundColor: Colors.transparent,
    builder: (_) => _EscalateDisputeSheet(repository: repository, item: item),
  );
}

/// Bottom sheet cho phép Worker bổ sung bằng chứng vào hồ sơ tranh chấp (UC-98).
Future<bool?> showAddDisputeEvidenceSheet(
  BuildContext context, {
  required ProposalRepository repository,
  required WorkerDisputeItem item,
}) {
  return showModalBottomSheet<bool>(
    context: context,
    isScrollControlled: true,
    backgroundColor: Colors.transparent,
    builder: (_) => _AddDisputeEvidenceSheet(repository: repository, item: item),
  );
}

class _EscalateDisputeSheet extends StatefulWidget {
  final ProposalRepository repository;
  final WorkerDisputeItem item;

  const _EscalateDisputeSheet({required this.repository, required this.item});

  @override
  State<_EscalateDisputeSheet> createState() => _EscalateDisputeSheetState();
}

class _EscalateDisputeSheetState extends State<_EscalateDisputeSheet> {
  final TextEditingController _reasonCtrl = TextEditingController();
  bool _submitting = false;
  String? _errorText;

  @override
  void dispose() {
    _reasonCtrl.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final reason = _reasonCtrl.text.trim();
    if (reason.isEmpty) {
      setState(() => _errorText = 'Vui lòng nhập lý do kháng nghị lên Quản trị viên.');
      return;
    }
    setState(() {
      _submitting = true;
      _errorText = null;
    });
    try {
      await widget.repository.escalateDispute(widget.item.id, reason);
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) {
        setState(() {
          _submitting = false;
          _errorText = e.toString();
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    final bottomInset = MediaQuery.viewInsetsOf(context).bottom;
    return Padding(
      padding: EdgeInsets.only(bottom: bottomInset),
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 20),
        decoration: BoxDecoration(
          color: cani.surface,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(20)),
        ),
        child: SafeArea(
          top: false,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(
                'Kháng nghị lên Quản trị viên',
                style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: cani.textMain),
              ),
              const SizedBox(height: 6),
              Text(
                'Trong vòng 7 ngày kể từ quyết định cấp 1, bạn có thể yêu cầu Quản trị viên xem xét và ra phán quyết cuối cùng.',
                style: TextStyle(fontSize: 12, color: cani.textMuted),
              ),
              const SizedBox(height: 12),
              TextField(
                controller: _reasonCtrl,
                maxLines: 4,
                maxLength: 2000,
                decoration: InputDecoration(
                  hintText: 'Nêu rõ căn cứ hoặc bằng chứng chứng minh quyết định chưa thỏa đáng...',
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                ),
              ),
              if (_errorText != null) ...[
                const SizedBox(height: 8),
                Text(_errorText!, style: TextStyle(fontSize: 12, color: cani.danger, fontWeight: FontWeight.w600)),
              ],
              const SizedBox(height: 12),
              FilledButton(
                onPressed: _submitting ? null : _submit,
                style: FilledButton.styleFrom(backgroundColor: cani.brand, minimumSize: const Size.fromHeight(46)),
                child: Text(_submitting ? 'Đang gửi kháng nghị...' : 'Gửi kháng nghị'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _AddDisputeEvidenceSheet extends StatefulWidget {
  final ProposalRepository repository;
  final WorkerDisputeItem item;

  const _AddDisputeEvidenceSheet({required this.repository, required this.item});

  @override
  State<_AddDisputeEvidenceSheet> createState() => _AddDisputeEvidenceSheetState();
}

class _AddDisputeEvidenceSheetState extends State<_AddDisputeEvidenceSheet> {
  final TextEditingController _labelCtrl = TextEditingController();
  String? _uploadedUrl;
  Uint8List? _previewBytes;
  bool _uploading = false;
  bool _submitting = false;
  String? _errorText;

  @override
  void dispose() {
    _labelCtrl.dispose();
    super.dispose();
  }

  Future<void> _capturePhoto() async {
    final scanResult = await Navigator.of(context).push<CardScanResult>(
      MaterialPageRoute(builder: (_) => const CardScannerScreen(scanType: ScanType.workProof)),
    );
    if (scanResult == null || !mounted) return;
    setState(() {
      _uploading = true;
      _errorText = null;
    });
    try {
      final url = await widget.repository.uploadProofBytes(scanResult.bytes, scanResult.fileName);
      if (!mounted) return;
      setState(() {
        _uploading = false;
        _uploadedUrl = url;
        _previewBytes = scanResult.bytes;
      });
    } catch (e) {
      if (mounted) {
        setState(() {
          _uploading = false;
          _errorText = 'Không thể tải ảnh minh chứng: $e';
        });
      }
    }
  }

  Future<void> _submit() async {
    final url = _uploadedUrl?.trim();
    if (url == null || url.isEmpty) {
      setState(() => _errorText = 'Vui lòng chụp ảnh minh chứng trước khi lưu.');
      return;
    }
    setState(() {
      _submitting = true;
      _errorText = null;
    });
    try {
      await widget.repository.addDisputeEvidence(
        widget.item.id,
        fileType: 'IMAGE',
        fileUrl: url,
        label: _labelCtrl.text.trim(),
      );
      if (mounted) Navigator.pop(context, true);
    } catch (e) {
      if (mounted) {
        setState(() {
          _submitting = false;
          _errorText = e.toString();
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    final bottomInset = MediaQuery.viewInsetsOf(context).bottom;
    return Padding(
      padding: EdgeInsets.only(bottom: bottomInset),
      child: Container(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 20),
        decoration: BoxDecoration(
          color: cani.surface,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(20)),
        ),
        child: SafeArea(
          top: false,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text('Bổ sung bằng chứng', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w800, color: cani.textMain)),
              const SizedBox(height: 12),
              OutlinedButton.icon(
                onPressed: _uploading || _submitting ? null : _capturePhoto,
                icon: const Icon(Icons.camera_alt_outlined),
                label: Text(_uploading ? 'Đang tải ảnh lên...' : (_uploadedUrl != null ? 'Chụp lại ảnh khác' : 'Chụp ảnh bằng chứng')),
              ),
              if (_previewBytes != null) ...[
                const SizedBox(height: 10),
                ClipRRect(
                  borderRadius: BorderRadius.circular(10),
                  child: Image.memory(_previewBytes!, height: 140, fit: BoxFit.cover),
                ),
              ],
              const SizedBox(height: 10),
              TextField(
                controller: _labelCtrl,
                maxLength: 255,
                decoration: InputDecoration(
                  hintText: 'Mô tả ngắn cho bằng chứng (tùy chọn)',
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
                ),
              ),
              if (_errorText != null) ...[
                const SizedBox(height: 6),
                Text(_errorText!, style: TextStyle(fontSize: 12, color: cani.danger, fontWeight: FontWeight.w600)),
              ],
              const SizedBox(height: 10),
              FilledButton(
                onPressed: _uploading || _submitting || _uploadedUrl == null ? null : _submit,
                style: FilledButton.styleFrom(backgroundColor: cani.brand, minimumSize: const Size.fromHeight(46)),
                child: Text(_submitting ? 'Đang lưu bằng chứng...' : 'Lưu bằng chứng'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
