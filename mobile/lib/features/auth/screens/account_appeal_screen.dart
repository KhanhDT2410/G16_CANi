import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/features/auth/data/auth_repository.dart';
import 'package:cani/features/auth/models/account_appeal_model.dart';
import 'package:cani/features/auth/widgets/auth_error_banner.dart';

class AccountAppealScreen extends ConsumerStatefulWidget {
  const AccountAppealScreen({super.key, this.initialEmail = '', this.initialMessage});

  final String initialEmail;
  final String? initialMessage;

  @override
  ConsumerState<AccountAppealScreen> createState() => _AccountAppealScreenState();
}

class _AccountAppealScreenState extends ConsumerState<AccountAppealScreen> {
  late final TextEditingController _emailCtrl;
  final TextEditingController _contentCtrl = TextEditingController();

  String _category = 'RELIABILITY_RECOVERY';
  AccountLockInfoModel? _lockInfo;
  AccountAppealModel? _latestAppeal;
  final List<String> _uploadedUrls = <String>[];
  bool _loading = false;
  bool _uploading = false;

  @override
  void initState() {
    super.initState();
    _emailCtrl = TextEditingController(text: widget.initialEmail);
    if (widget.initialEmail.trim().isNotEmpty) {
      WidgetsBinding.instance.addPostFrameCallback((_) => _lookupStatus());
    }
  }

  @override
  void dispose() {
    _emailCtrl.dispose();
    _contentCtrl.dispose();
    super.dispose();
  }

  Future<void> _lookupStatus() async {
    final email = _emailCtrl.text.trim();
    if (email.isEmpty) return;
    setState(() => _loading = true);
    try {
      final repo = ref.read(authRepositoryProvider);
      final info = await repo.getAccountLockInfo(email);
      final appeal = await repo.getAccountAppealStatus(email);
      if (mounted) {
        setState(() {
          _lockInfo = info;
          _latestAppeal = appeal;
        });
      }
    } catch (e) {
      _showMsg(e.toString().replaceFirst('Exception: ', ''), isError: true);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  Future<void> _pickAndUpload() async {
    final result = await FilePickerPlatform.instance.pickFiles(
      type: FileType.custom,
      allowedExtensions: const ['jpg', 'jpeg', 'png', 'pdf'],
    );
    final file = result.firstOrNull;
    if (file?.path == null) return;

    setState(() => _uploading = true);
    try {
      final url = await ref.read(authRepositoryProvider).uploadAppealEvidence(file!.path!, file.name);
      if (url.isNotEmpty && mounted) {
        setState(() => _uploadedUrls.add(url));
        _showMsg('Đã tải minh chứng lên thành công.');
      }
    } catch (e) {
      _showMsg(e.toString().replaceFirst('Exception: ', ''), isError: true);
    } finally {
      if (mounted) setState(() => _uploading = false);
    }
  }

  Future<void> _submitAppeal() async {
    final email = _emailCtrl.text.trim();
    final content = _contentCtrl.text.trim();
    if (email.isEmpty || content.length < 10) {
      _showMsg('Vui lòng nhập email và nội dung giải trình tối thiểu 10 ký tự.', isError: true);
      return;
    }
    setState(() => _loading = true);
    try {
      final created = await ref.read(authRepositoryProvider).submitAccountAppeal(
            email: email,
            reasonCategory: _category,
            appealContent: content,
            attachmentUrls: _uploadedUrls.isEmpty ? null : _uploadedUrls.join(','),
          );
      if (mounted) {
        setState(() => _latestAppeal = created);
        _showMsg('Đã gửi đơn giải trình mở khóa tài khoản!');
      }
    } catch (e) {
      _showMsg(e.toString().replaceFirst('Exception: ', ''), isError: true);
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  void _showMsg(String msg, {bool isError = false}) {
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(msg),
        backgroundColor: isError ? Theme.of(context).colorScheme.error : Colors.green,
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(title: const Text('Giải Trình Khóa Tài Khoản')),
      body: SingleChildScrollView(
        padding: const EdgeInsets.all(20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (widget.initialMessage case final String message) ...[
              AuthErrorBanner(errorMessage: message),
              const SizedBox(height: 16),
            ],
            Row(
              children: [
                Expanded(
                  child: TextField(
                    controller: _emailCtrl,
                    keyboardType: TextInputType.emailAddress,
                    decoration: const InputDecoration(
                      labelText: 'Email tài khoản bị khóa',
                      border: OutlineInputBorder(),
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                FilledButton(
                  onPressed: _loading ? null : _lookupStatus,
                  child: const Text('Tra cứu'),
                ),
              ],
            ),
            const SizedBox(height: 16),
            if (_lockInfo != null)
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(12),
                  child: Text(
                    !_lockInfo!.found
                        ? 'Không tìm thấy tài khoản với email này.'
                        : _lockInfo!.isLocked
                            ? 'Trạng thái: ${_lockInfo!.status}\nLý do khóa: ${_lockInfo!.lockReason}'
                            : 'Tài khoản đang hoạt động bình thường (ACTIVE). Bạn có thể quay lại đăng nhập.',
                    style: theme.textTheme.bodyMedium,
                  ),
                ),
              ),
            if (_latestAppeal != null) ...[
              const SizedBox(height: 12),
              Card(
                child: Padding(
                  padding: const EdgeInsets.all(12),
                  child: Text(
                    'Đơn gần nhất: ${_latestAppeal!.status}\nNội dung: ${_latestAppeal!.appealContent}'
                    '${_latestAppeal!.adminNotes != null ? '\nPhản hồi BQT: ${_latestAppeal!.adminNotes}' : ''}',
                    style: theme.textTheme.bodyMedium,
                  ),
                ),
              ),
            ],
            const SizedBox(height: 16),
            DropdownButtonFormField<String>(
              initialValue: _category,
              decoration: const InputDecoration(labelText: 'Nhóm nguyên nhân', border: OutlineInputBorder()),
              items: const [
                DropdownMenuItem(value: 'RELIABILITY_RECOVERY', child: Text('Sự cố bất khả kháng / Khôi phục điểm')),
                DropdownMenuItem(value: 'MISTAKE_LOCK', child: Text('Nhầm lẫn hệ thống / Khiếu nại khóa')),
                DropdownMenuItem(value: 'RESOLVED_VIOLATION', child: Text('Đã khắc phục vi phạm & cam kết')),
              ],
              onChanged: (v) => setState(() => _category = v ?? _category),
            ),
            const SizedBox(height: 12),
            TextField(
              controller: _contentCtrl,
              maxLines: 4,
              decoration: const InputDecoration(
                labelText: 'Nội dung giải trình (tối thiểu 10 ký tự)',
                border: OutlineInputBorder(),
              ),
            ),
            const SizedBox(height: 12),
            OutlinedButton.icon(
              onPressed: _uploading ? null : _pickAndUpload,
              icon: const Icon(Icons.upload_file),
              label: Text(_uploading ? 'Đang tải minh chứng...' : 'Đính kèm minh chứng (${_uploadedUrls.length})'),
            ),
            const SizedBox(height: 16),
            FilledButton(
              onPressed: _loading ? null : _submitAppeal,
              child: Text(_loading ? 'Đang gửi...' : 'Gửi Đơn Giải Trình'),
            ),
          ],
        ),
      ),
    );
  }
}
