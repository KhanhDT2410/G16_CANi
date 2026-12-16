import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/features/worker_groups/models/worker_group_models.dart';
import 'package:cani/features/worker_groups/providers/worker_group_provider.dart';
import 'package:cani/features/skill_verification/providers/skill_verification_provider.dart';

class CreateGroupBottomSheet extends ConsumerStatefulWidget {
  final WorkerGroupModel? initialGroup;

  const CreateGroupBottomSheet({super.key, this.initialGroup});

  @override
  ConsumerState<CreateGroupBottomSheet> createState() =>
      _CreateGroupBottomSheetState();
}

class _CreateGroupBottomSheetState
    extends ConsumerState<CreateGroupBottomSheet> {
  final _formKey = GlobalKey<FormState>();
  final _nameController = TextEditingController();
  final _descController = TextEditingController();

  String? _selectedSkill;
  int _minSize = 2;
  int _maxSize = 15;
  bool _isSubmitting = false;

  bool get _isEditMode => widget.initialGroup != null;

  @override
  void initState() {
    super.initState();
    final g = widget.initialGroup;
    if (g != null) {
      _nameController.text = g.name;
      _descController.text = g.description ?? '';
      _selectedSkill = g.skillFocus;
      _minSize = g.minSize < 2 ? 2 : g.minSize;
      _maxSize = g.maxSize < _minSize ? _minSize : g.maxSize;
    }
  }

  @override
  void dispose() {
    _nameController.dispose();
    _descController.dispose();
    super.dispose();
  }

  Future<void> _submit(String skillFocus) async {
    if (!_formKey.currentState!.validate()) return;

    setState(() => _isSubmitting = true);

    final trimmedName = _nameController.text.trim();
    final trimmedDesc = _descController.text.trim();

    final ({bool success, String? message}) result;
    if (_isEditMode) {
      result = await ref.read(workerGroupsProvider.notifier).updateGroup(
        widget.initialGroup!.groupId,
        {
          'name': trimmedName,
          'description': trimmedDesc,
          'skillFocus': skillFocus,
          'minSize': _minSize,
          'maxSize': _maxSize,
        },
      );
    } else {
      final model = CreateWorkerGroupModel(
        name: trimmedName,
        description: trimmedDesc.isEmpty ? null : trimmedDesc,
        skillFocus: skillFocus,
        minSize: _minSize,
        maxSize: _maxSize,
      );
      result = await ref.read(workerGroupsProvider.notifier).createGroup(model);
    }

    if (!mounted) return;
    setState(() => _isSubmitting = false);

    if (result.success) {
      Navigator.of(context).pop(true);
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            _isEditMode
                ? 'Đã cập nhật thông tin đội "$trimmedName"!'
                : 'Lập đội "$trimmedName" thành công!',
          ),
          backgroundColor: Theme.of(context).colorScheme.primary,
        ),
      );
    } else {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            result.message ??
                (_isEditMode
                    ? 'Cập nhật thông tin đội thất bại!'
                    : 'Lập đội thất bại. Vui lòng kiểm tra lại thông tin!'),
          ),
          backgroundColor: Theme.of(context).colorScheme.error,
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final bottomInset = MediaQuery.of(context).viewInsets.bottom;
    final skillState = ref.watch(skillVerificationProvider);
    final skillNames = skillState.taxonomy.map((s) => s.name).toList();
    final baseSkills = skillNames.isNotEmpty
        ? skillNames
        : const [
            'Phục vụ bàn',
            'Pha chế',
            'Bếp / Phụ bếp',
            'Đón khách / Lễ tân',
            'Điều phối âm thanh ánh sáng',
            'Dựng sân khấu / Hậu cần',
            'Thu ngân',
            'PG / PB',
            'Bảo vệ / An ninh',
            'MC / Hoạt náo',
          ];

    final skillOptions = [
      ...baseSkills,
      if (_selectedSkill != null &&
          _selectedSkill!.isNotEmpty &&
          !baseSkills.contains(_selectedSkill))
        _selectedSkill!,
    ];

    final currentSkill =
        (_selectedSkill != null && skillOptions.contains(_selectedSkill))
            ? _selectedSkill!
            : skillOptions.first;

    final minOptions = ({2, 3, 5, 8, 10, _minSize}).toList()..sort();
    final maxOptions = ({5, 10, 15, 20, 30, 50, _maxSize})
        .where((count) => count >= _minSize)
        .toList()
      ..sort();

    final labelStyle = theme.textTheme.labelLarge?.copyWith(
      fontWeight: FontWeight.w600,
      color: colorScheme.onSurface,
    );

    return Container(
      padding: EdgeInsets.fromLTRB(20, 16, 20, 20 + bottomInset),
      decoration: BoxDecoration(
        color: colorScheme.surface,
        borderRadius: const BorderRadius.vertical(top: Radius.circular(24)),
      ),
      child: SingleChildScrollView(
        child: Form(
          key: _formKey,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Center(
                child: Container(
                  width: 40,
                  height: 4,
                  margin: const EdgeInsets.only(bottom: 16),
                  decoration: BoxDecoration(
                    color: colorScheme.outlineVariant,
                    borderRadius: BorderRadius.circular(99),
                  ),
                ),
              ),
              Row(
                children: [
                  Container(
                    padding: const EdgeInsets.all(8),
                    decoration: BoxDecoration(
                      color: colorScheme.primaryContainer.withValues(alpha: 0.4),
                      borderRadius: BorderRadius.circular(10),
                      border: Border.all(color: colorScheme.primaryContainer),
                    ),
                    child: Icon(
                      _isEditMode ? Icons.edit_rounded : Icons.group_add_rounded,
                      color: colorScheme.primary,
                      size: 22,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      _isEditMode ? 'Chỉnh Sửa Thông Tin Đội' : 'Lập Đội Mới',
                      style: theme.textTheme.titleLarge?.copyWith(
                        fontWeight: FontWeight.bold,
                        color: colorScheme.onSurface,
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 16),

              // Tên đội
              Text('Tên đội *', style: labelStyle),
              const SizedBox(height: 6),
              TextFormField(
                controller: _nameController,
                decoration: InputDecoration(
                  hintText: 'VD: Đội Tiệc Cưới Sài Gòn Chuyên Nghiệp',
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                  ),
                  contentPadding:
                      const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                ),
                validator: (val) {
                  if (val == null || val.trim().isEmpty) {
                    return 'Vui lòng nhập tên nhóm';
                  }
                  if (val.trim().length < 3) {
                    return 'Tên nhóm tối thiểu 3 ký tự';
                  }
                  return null;
                },
              ),
              const SizedBox(height: 14),

              // Kỹ năng trọng tâm
              Text('Lĩnh vực / Kỹ năng trọng tâm *', style: labelStyle),
              const SizedBox(height: 6),
              DropdownButtonFormField<String>(
                key: ValueKey('skill_$currentSkill'),
                initialValue: currentSkill,
                isExpanded: true,
                decoration: InputDecoration(
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                  ),
                  contentPadding:
                      const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                  helperText:
                      'Dùng để giới thiệu đội & tìm kiếm; ghép ca tự động dựa trên kỹ năng đã xác minh của từng thành viên.',
                  helperMaxLines: 2,
                ),
                items: skillOptions.map((opt) {
                  return DropdownMenuItem(
                    value: opt,
                    child: Text(
                      opt,
                      style: theme.textTheme.bodyMedium,
                      overflow: TextOverflow.ellipsis,
                    ),
                  );
                }).toList(),
                onChanged: (val) {
                  if (val != null) setState(() => _selectedSkill = val);
                },
              ),
              const SizedBox(height: 14),

              // Quy mô thành viên
              Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('Tối thiểu (ghép ca)', style: labelStyle),
                        const SizedBox(height: 6),
                        DropdownButtonFormField<int>(
                          key: ValueKey('min_size_$_minSize'),
                          initialValue: _minSize,
                          decoration: InputDecoration(
                            border: OutlineInputBorder(
                              borderRadius: BorderRadius.circular(12),
                            ),
                            contentPadding: const EdgeInsets.symmetric(
                                horizontal: 12, vertical: 10),
                          ),
                          items: minOptions.map((count) {
                            return DropdownMenuItem(
                              value: count,
                              child: Text('$count người'),
                            );
                          }).toList(),
                          onChanged: (val) {
                            if (val != null) {
                              const defaultMaxOptions = [5, 10, 15, 20, 30, 50];
                              setState(() {
                                _minSize = val;
                                if (_maxSize < _minSize) {
                                  _maxSize = defaultMaxOptions.firstWhere(
                                    (o) => o >= _minSize,
                                    orElse: () => 50,
                                  );
                                }
                              });
                            }
                          },
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('Tối đa (sĩ số đội)', style: labelStyle),
                        const SizedBox(height: 6),
                        DropdownButtonFormField<int>(
                          key: ValueKey('max_size_${_minSize}_$_maxSize'),
                          initialValue: _maxSize,
                          decoration: InputDecoration(
                            border: OutlineInputBorder(
                              borderRadius: BorderRadius.circular(12),
                            ),
                            contentPadding: const EdgeInsets.symmetric(
                                horizontal: 12, vertical: 10),
                          ),
                          items: maxOptions.map((count) {
                            return DropdownMenuItem(
                              value: count,
                              child: Text('$count người'),
                            );
                          }).toList(),
                          onChanged: (val) {
                            if (val != null) setState(() => _maxSize = val);
                          },
                        ),
                      ],
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 6),
              Text(
                'Đội chỉ được đề xuất cho các ca còn trống từ $_minSize chỗ trở lên và có đủ $_minSize thành viên đủ điều kiện.',
                style: theme.textTheme.bodySmall?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
              const SizedBox(height: 14),

              // Mô tả
              Text('Mô tả kinh nghiệm / tiêu chí của đội', style: labelStyle),
              const SizedBox(height: 6),
              TextFormField(
                controller: _descController,
                maxLines: 3,
                decoration: InputDecoration(
                  hintText:
                      'VD: Đội chuyên nghiệp, đã phục vụ nhiều tiệc lớn tại Gem Center, White Palace...',
                  border: OutlineInputBorder(
                    borderRadius: BorderRadius.circular(12),
                  ),
                  contentPadding: const EdgeInsets.all(12),
                ),
              ),
              const SizedBox(height: 20),

              // Nút tạo nhóm
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: _isSubmitting ? null : () => _submit(currentSkill),
                  style: FilledButton.styleFrom(
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(12),
                    ),
                    padding: const EdgeInsets.symmetric(vertical: 14),
                  ),
                  child: _isSubmitting
                      ? SizedBox(
                          height: 20,
                          width: 20,
                          child: CircularProgressIndicator(
                            strokeWidth: 2,
                            color: colorScheme.onPrimary,
                          ),
                        )
                      : Text(
                          _isEditMode ? 'Lưu thay đổi' : 'Lập đội',
                          style: const TextStyle(
                            fontSize: 15,
                            fontWeight: FontWeight.bold,
                          ),
                        ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
