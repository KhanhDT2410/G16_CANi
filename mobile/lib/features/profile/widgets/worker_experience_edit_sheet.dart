import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/features/profile/models/worker_experience_model.dart';
import 'package:cani/features/profile/providers/worker_experience_provider.dart';
import 'package:cani/features/profile/widgets/profile_tokens.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';

class WorkerExperienceEditSheet extends ConsumerStatefulWidget {
  const WorkerExperienceEditSheet({
    super.key,
    this.initialExperience,
    this.focusBio = false,
  });

  final WorkerExperienceModel? initialExperience;
  final bool focusBio;

  @override
  ConsumerState<WorkerExperienceEditSheet> createState() => _WorkerExperienceEditSheetState();
}

class _WorkerExperienceEditSheetState extends ConsumerState<WorkerExperienceEditSheet> {
  late final TextEditingController _bioController;
  late final FocusNode _bioFocusNode;
  bool _isSaving = false;

  @override
  void initState() {
    super.initState();
    _bioController = TextEditingController(
      text: widget.initialExperience?.bio ?? '',
    );
    _bioFocusNode = FocusNode();

    if (widget.focusBio) {
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (mounted) {
          _bioFocusNode.requestFocus();
        }
      });
    }
  }

  @override
  void dispose() {
    _bioController.dispose();
    _bioFocusNode.dispose();
    super.dispose();
  }

  Future<void> _handleSave() async {
    final bio = _bioController.text.trim();
    final currentYears = widget.initialExperience?.yearsExperience ?? 0;

    setState(() => _isSaving = true);

    final success = await ref.read(workerExperienceProvider.notifier).updateExperience(
          yearsExperience: currentYears,
          bio: bio,
        );

    if (!mounted) return;
    setState(() => _isSaving = false);

    if (success) {
      final messenger = ScaffoldMessenger.maybeOf(context);
      Navigator.of(context).pop();
      CaniSnackBar.show(
        context,
        message: 'Cập nhật giới thiệu bản thân thành công!',
        tone: CaniNoticeTone.success,
        messenger: messenger,
      );
    } else {
      CaniSnackBar.show(
        context,
        message: 'Có lỗi xảy ra khi cập nhật giới thiệu.',
        tone: CaniNoticeTone.error,
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).profileX;

    return Padding(
      padding: EdgeInsets.only(
        bottom: MediaQuery.of(context).viewInsets.bottom,
        left: 20,
        right: 20,
        top: 20,
      ),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const Icon(Icons.edit_note_rounded, color: Color(0xFF0066FF), size: 24),
                const SizedBox(width: 8),
                Text(
                  'Cập nhật Giới thiệu bản thân',
                  style: Theme.of(context).textTheme.titleMedium?.copyWith(
                        fontWeight: FontWeight.bold,
                        color: t.text,
                      ),
                ),
                const Spacer(),
                IconButton(
                  icon: const Icon(Icons.close),
                  onPressed: () => Navigator.of(context).pop(),
                ),
              ],
            ),
            const SizedBox(height: 16),
            Text(
              'Giới thiệu bản thân',
              style: TextStyle(fontSize: 13, fontWeight: FontWeight.w600, color: t.text),
            ),
            const SizedBox(height: 6),
            TextField(
              controller: _bioController,
              focusNode: _bioFocusNode,
              maxLines: 4,
              maxLength: 500,
              decoration: InputDecoration(
                hintText: 'Mô tả ngắn gọn kinh nghiệm, phong cách làm việc, thế mạnh cá nhân...',
                filled: true,
                fillColor: t.surface,
                border: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(10),
                  borderSide: BorderSide(color: t.border),
                ),
              ),
            ),
            const SizedBox(height: 16),
            SizedBox(
              width: double.infinity,
              height: 48,
              child: ElevatedButton(
                onPressed: _isSaving ? null : _handleSave,
                style: ElevatedButton.styleFrom(
                  backgroundColor: const Color(0xFF0066FF),
                  foregroundColor: Colors.white,
                  shape: RoundedRectangleBorder(
                    borderRadius: BorderRadius.circular(10),
                  ),
                ),
                child: _isSaving
                    ? const SizedBox(
                        width: 20,
                        height: 20,
                        child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white),
                      )
                    : const Text(
                        'Lưu giới thiệu bản thân',
                        style: TextStyle(fontSize: 15, fontWeight: FontWeight.w700),
                      ),
              ),
            ),
            const SizedBox(height: 24),
          ],
        ),
      ),
    );
  }
}
