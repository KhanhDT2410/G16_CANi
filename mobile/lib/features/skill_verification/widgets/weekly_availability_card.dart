import 'package:flutter/material.dart';

import 'package:cani/app/cani_tokens.dart';

class TimeSlotConfig {
  final String id;
  String name; // 'Ca Sáng', 'Ca Chiều', 'Ca Tối', 'Cả ngày', 'Tùy chỉnh'
  String startTime;
  String endTime;

  TimeSlotConfig({
    required this.id,
    required this.name,
    required this.startTime,
    required this.endTime,
  });

  TimeSlotConfig copyWith({
    String? id,
    String? name,
    String? startTime,
    String? endTime,
  }) {
    return TimeSlotConfig(
      id: id ?? this.id,
      name: name ?? this.name,
      startTime: startTime ?? this.startTime,
      endTime: endTime ?? this.endTime,
    );
  }
}

class DayScheduleConfig {
  final int dayOfWeek; // 1=T2 ... 6=T7, 0=CN
  final String label;
  bool enabled;
  List<TimeSlotConfig> slots;

  DayScheduleConfig({
    required this.dayOfWeek,
    required this.label,
    this.enabled = false,
    List<TimeSlotConfig>? slots,
  }) : slots = slots ?? [];
}

class WeeklyAvailabilityCard extends StatelessWidget {
  final List<DayScheduleConfig> days;
  final void Function(String preset) onApplyPreset;
  final void Function(DayScheduleConfig day, TimeSlotConfig slot, bool isStart) onPickTime;
  final void Function(DayScheduleConfig day, String shiftName, String start, String end) onToggleShiftPeriod;
  final void Function(DayScheduleConfig day, TimeSlotConfig slot) onRemoveSlot;
  final void Function(DayScheduleConfig day) onAddCustomSlot;
  final void Function(DayScheduleConfig day, bool enabled) onToggleDay;

  const WeeklyAvailabilityCard({
    super.key,
    required this.days,
    required this.onApplyPreset,
    required this.onPickTime,
    required this.onToggleShiftPeriod,
    required this.onRemoveSlot,
    required this.onAddCustomSlot,
    required this.onToggleDay,
  });

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).cani;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final accentBlue = isDark ? const Color(0xFF60A5FA) : const Color(0xFF0066FF);
    final accentBlueBg = isDark ? const Color(0xFF1E3A8A).withValues(alpha: 0.35) : const Color(0xFFEFF6FF);
    final accentBlueBorder = isDark ? const Color(0xFF3B82F6).withValues(alpha: 0.45) : const Color(0xFFBFDBFE);
    final accentTeal = isDark ? const Color(0xFF2DD4BF) : const Color(0xFF0D9488);
    final accentTealBg = isDark ? const Color(0xFF134E4A).withValues(alpha: 0.45) : const Color(0xFFF0FDFA);
    final accentTealBorder = isDark ? const Color(0xFF2DD4BF).withValues(alpha: 0.4) : const Color(0xFF99F6E4);
    final activeCount = days.where((d) => d.enabled && d.slots.isNotEmpty).length;
    final totalSlotsCount = days.where((d) => d.enabled).fold<int>(0, (sum, d) => sum + d.slots.length);

    return Container(
      padding: const EdgeInsets.all(16),
      decoration: BoxDecoration(
        color: t.surface,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: t.border),
        boxShadow: [
          BoxShadow(
            color: Colors.black.withValues(alpha: isDark ? 0.24 : 0.04),
            blurRadius: 10,
            offset: const Offset(0, 4),
          ),
        ],
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // ---------------------------------------------------------------
          // 1. HEADER
          // ---------------------------------------------------------------
          Row(
            children: [
              Container(
                padding: const EdgeInsets.all(7),
                decoration: BoxDecoration(
                  color: accentTealBg,
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Icon(Icons.calendar_month_rounded, color: accentTeal, size: 18),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Lịch rảnh cố định hàng tuần',
                      style: TextStyle(
                        fontWeight: FontWeight.w800,
                        fontSize: 15,
                        color: t.textMain,
                      ),
                    ),
                    Text(
                      activeCount > 0
                          ? 'Đã bật $activeCount ngày ($totalSlotsCount ca/tuần)'
                          : 'Đang ở chế độ linh hoạt (nhận mọi ca)',
                      style: TextStyle(
                        fontSize: 12,
                        color: activeCount > 0 ? accentTeal : t.textMuted,
                        fontWeight: activeCount > 0 ? FontWeight.w700 : FontWeight.normal,
                      ),
                    ),
                  ],
                ),
              ),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                decoration: BoxDecoration(
                  color: activeCount > 0 ? accentTealBg : t.canvas,
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(
                    color: activeCount > 0 ? accentTealBorder : t.borderStrong,
                  ),
                ),
                child: Text(
                  '$activeCount/7 ngày',
                  style: TextStyle(
                    fontWeight: FontWeight.w800,
                    fontSize: 12,
                    color: activeCount > 0 ? accentTeal : t.textMuted,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 14),

          // ---------------------------------------------------------------
          // 2. MẪU LỊCH CHỌN NHANH (PRESETS)
          // ---------------------------------------------------------------
          Text(
            'Mẫu lịch nhanh:',
            style: TextStyle(fontWeight: FontWeight.w700, fontSize: 12.5, color: t.textBody),
          ),
          const SizedBox(height: 6),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              children: [
                _buildPresetButton(
                  t: t,
                  accentBlue: accentBlue,
                  accentBlueBg: accentBlueBg,
                  accentBlueBorder: accentBlueBorder,
                  icon: Icons.nights_stay_outlined,
                  label: 'Tối T2-T6 (18h-23h)',
                  onTap: () => onApplyPreset('EVENINGS'),
                ),
                const SizedBox(width: 6),
                _buildPresetButton(
                  t: t,
                  accentBlue: accentBlue,
                  accentBlueBg: accentBlueBg,
                  accentBlueBorder: accentBlueBorder,
                  icon: Icons.weekend_outlined,
                  label: 'Cuối tuần T7-CN',
                  onTap: () => onApplyPreset('WEEKENDS'),
                ),
                const SizedBox(width: 6),
                _buildPresetButton(
                  t: t,
                  accentBlue: accentBlue,
                  accentBlueBg: accentBlueBg,
                  accentBlueBorder: accentBlueBorder,
                  icon: Icons.bolt_rounded,
                  label: 'Cả tuần (08h-22h)',
                  onTap: () => onApplyPreset('FULL_WEEK'),
                ),
                const SizedBox(width: 6),
                _buildPresetButton(
                  t: t,
                  accentBlue: accentBlue,
                  accentBlueBg: accentBlueBg,
                  accentBlueBorder: accentBlueBorder,
                  icon: Icons.clear_all_rounded,
                  label: 'Linh hoạt (Xóa trắng)',
                  onTap: () => onApplyPreset('CLEAR_ALL'),
                  isNeutral: true,
                ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          Divider(height: 1, color: t.border),
          const SizedBox(height: 12),

          // ---------------------------------------------------------------
          // 3. DANH SÁCH 7 NGÀY (HỖ TRỢ NHIỀU CA TRONG NGÀY)
          // ---------------------------------------------------------------
          ...days.map((day) => _buildDayTile(day, t, accentBlue, accentBlueBg, accentTeal, isDark)),
        ],
      ),
    );
  }

  Widget _buildPresetButton({
    required CaniTokens t,
    required Color accentBlue,
    required Color accentBlueBg,
    required Color accentBlueBorder,
    required IconData icon,
    required String label,
    required VoidCallback onTap,
    bool isNeutral = false,
  }) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(8),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
        decoration: BoxDecoration(
          color: isNeutral ? t.canvas : accentBlueBg,
          borderRadius: BorderRadius.circular(8),
          border: Border.all(
            color: isNeutral ? t.border : accentBlueBorder,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              icon,
              size: 14,
              color: isNeutral ? t.textMuted : accentBlue,
            ),
            const SizedBox(width: 4),
            Text(
              label,
              style: TextStyle(
                fontSize: 11.5,
                fontWeight: FontWeight.w700,
                color: isNeutral ? t.textBody : accentBlue,
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildDayTile(
    DayScheduleConfig day,
    CaniTokens t,
    Color accentBlue,
    Color accentBlueBg,
    Color accentTeal,
    bool isDark,
  ) {
    String summaryText;
    if (!day.enabled) {
      summaryText = 'Linh hoạt / Bận (Không nhận lịch cố định)';
    } else if (day.slots.isEmpty) {
      summaryText = 'Đang bật - Chưa chọn ca rảnh';
    } else {
      summaryText = '${day.slots.length} ca: ${day.slots.map((s) => '${s.name} (${s.startTime}-${s.endTime})').join(', ')}';
    }

    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(
        color: day.enabled
            ? (isDark ? const Color(0xFF1E3A8A).withValues(alpha: 0.22) : const Color(0xFFF8FAFC))
            : t.canvas,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(
          color: day.enabled ? (isDark ? const Color(0xFF3B82F6).withValues(alpha: 0.55) : const Color(0xFF93C5FD)) : t.border,
          width: day.enabled ? 1.3 : 1.0,
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
            child: Row(
              children: [
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        day.label,
                        style: TextStyle(
                          fontWeight: FontWeight.w800,
                          fontSize: 13.5,
                          color: day.enabled ? t.textMain : t.textMuted,
                        ),
                      ),
                      Text(
                        summaryText,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 11.5,
                          color: day.enabled && day.slots.isNotEmpty ? accentTeal : t.textMuted,
                          fontWeight: day.enabled && day.slots.isNotEmpty ? FontWeight.w600 : FontWeight.normal,
                        ),
                      ),
                    ],
                  ),
                ),
                Switch.adaptive(
                  value: day.enabled,
                  activeTrackColor: const Color(0xFF0066FF),
                  onChanged: (val) => onToggleDay(day, val),
                ),
              ],
            ),
          ),
          if (day.enabled) ...[
            Divider(height: 1, indent: 12, endIndent: 12, color: t.border),
            Padding(
              padding: const EdgeInsets.fromLTRB(12, 8, 12, 10),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Chọn các ca rảnh trong ngày (có thể chọn nhiều ca):',
                    style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w600, color: t.textBody),
                  ),
                  const SizedBox(height: 6),

                  // CÁC CA ĐƯỢC CHỌN ĐỘC LẬP / ĐỒNG THỜI (MULTI-SELECT CHIPS)
                  SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(
                      children: [
                        _buildShiftPeriodToggle(day, 'Ca Sáng', '07:00', '12:00', t),
                        const SizedBox(width: 4),
                        _buildShiftPeriodToggle(day, 'Ca Chiều', '13:00', '18:00', t),
                        const SizedBox(width: 4),
                        _buildShiftPeriodToggle(day, 'Ca Tối', '18:00', '23:00', t),
                        const SizedBox(width: 4),
                        _buildShiftPeriodToggle(day, 'Cả ngày', '08:00', '22:00', t),
                      ],
                    ),
                  ),

                  // DANH SÁCH CHI TIẾT TỪNG KHUNG GIỜ ĐÃ CHỌN
                  if (day.slots.isNotEmpty) ...[
                    const SizedBox(height: 10),
                    ...day.slots.map((slot) => _buildSlotRow(day, slot, t, accentBlue, accentBlueBg)),
                  ],

                  // Nút thêm khung giờ tùy chỉnh
                  Align(
                    alignment: Alignment.centerLeft,
                    child: TextButton.icon(
                      onPressed: () => onAddCustomSlot(day),
                      icon: Icon(Icons.add_circle_outline_rounded, size: 15, color: accentBlue),
                      label: Text(
                        'Thêm khung giờ khác...',
                        style: TextStyle(fontSize: 11.5, fontWeight: FontWeight.w700, color: accentBlue),
                      ),
                      style: TextButton.styleFrom(
                        padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 2),
                        visualDensity: VisualDensity.compact,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ],
      ),
    );
  }

  Widget _buildShiftPeriodToggle(
    DayScheduleConfig day,
    String shiftName,
    String start,
    String end,
    CaniTokens t,
  ) {
    final isSelected = day.slots.any((s) => s.startTime == start && s.endTime == end);
    return InkWell(
      onTap: () => onToggleShiftPeriod(day, shiftName, start, end),
      borderRadius: BorderRadius.circular(6),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 5),
        decoration: BoxDecoration(
          color: isSelected ? const Color(0xFF0066FF) : t.surface,
          borderRadius: BorderRadius.circular(6),
          border: Border.all(
            color: isSelected ? const Color(0xFF0066FF) : t.borderStrong,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              isSelected ? Icons.check_circle_rounded : Icons.add_rounded,
              size: 13,
              color: isSelected ? Colors.white : t.textMuted,
            ),
            const SizedBox(width: 4),
            Text(
              '$shiftName (${start.substring(0, 2)}-${end.substring(0, 2)}h)',
              style: TextStyle(
                fontSize: 11,
                fontWeight: FontWeight.w700,
                color: isSelected ? Colors.white : t.textBody,
              ),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildSlotRow(
    DayScheduleConfig day,
    TimeSlotConfig slot,
    CaniTokens t,
    Color accentBlue,
    Color accentBlueBg,
  ) {
    return Container(
      margin: const EdgeInsets.only(bottom: 6),
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
      decoration: BoxDecoration(
        color: t.surface,
        borderRadius: BorderRadius.circular(8),
        border: Border.all(color: t.border),
      ),
      child: Row(
        children: [
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
            decoration: BoxDecoration(
              color: accentBlueBg,
              borderRadius: BorderRadius.circular(4),
            ),
            child: Text(
              slot.name,
              style: TextStyle(
                fontSize: 10.5,
                fontWeight: FontWeight.w800,
                color: accentBlue,
              ),
            ),
          ),
          const SizedBox(width: 8),

          // Picker: Giờ bắt đầu
          Expanded(
            child: _buildTimeChip(
              t: t,
              label: 'Từ: ${slot.startTime}',
              onTap: () => onPickTime(day, slot, true),
            ),
          ),
          Padding(
            padding: const EdgeInsets.symmetric(horizontal: 4),
            child: Icon(Icons.arrow_forward_rounded, size: 12, color: t.textMuted),
          ),
          // Picker: Giờ kết thúc
          Expanded(
            child: _buildTimeChip(
              t: t,
              label: 'Đến: ${slot.endTime}',
              onTap: () => onPickTime(day, slot, false),
            ),
          ),

          // Nút Xóa Slot này
          InkWell(
            onTap: () => onRemoveSlot(day, slot),
            borderRadius: BorderRadius.circular(12),
            child: const Padding(
              padding: EdgeInsets.all(4),
              child: Icon(Icons.close_rounded, size: 16, color: Color(0xFFEF4444)),
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildTimeChip({
    required CaniTokens t,
    required String label,
    required VoidCallback onTap,
  }) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(6),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 5),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: t.canvas,
          borderRadius: BorderRadius.circular(6),
          border: Border.all(color: t.borderStrong),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 11,
            fontWeight: FontWeight.w700,
            color: t.textMain,
          ),
        ),
      ),
    );
  }
}
