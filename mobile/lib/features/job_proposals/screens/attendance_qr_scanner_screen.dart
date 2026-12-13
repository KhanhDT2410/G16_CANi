import 'package:cani/app/cani_tokens.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:geolocator/geolocator.dart';
import 'package:mobile_scanner/mobile_scanner.dart';

import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/features/user_guides/user_guides.dart';
import '../data/proposal_repository.dart';
import '../models/proposal_models.dart';
import 'shift_completion_summary_screen.dart';

class AttendanceQrScannerScreen extends ConsumerStatefulWidget {
  final ShiftAssignmentItem assignment;
  final bool isCheckin; // true: Check-in, false: Check-out
  final String? proofImageUrl;

  const AttendanceQrScannerScreen({
    super.key,
    required this.assignment,
    required this.isCheckin,
    this.proofImageUrl,
  });

  @override
  ConsumerState<AttendanceQrScannerScreen> createState() => _AttendanceQrScannerScreenState();
}

class _AttendanceQrScannerScreenState extends ConsumerState<AttendanceQrScannerScreen> {
  final MobileScannerController _controller = MobileScannerController(
    detectionSpeed: DetectionSpeed.noDuplicates,
    formats: const [BarcodeFormat.qrCode],
  );

  bool _isProcessing = false;
  bool _isViewingGuide = false;
  bool _isFlashOn = false;
  double? _distanceMeters;

  @override
  void initState() {
    super.initState();
    _checkDistance();
  }

  Future<void> _checkDistance() async {
    final vLat = widget.assignment.venueLat;
    final vLng = widget.assignment.venueLng;
    if (vLat == null || vLng == null) {
      return;
    }
    try {
      final pos = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(
          accuracy: LocationAccuracy.medium,
          timeLimit: Duration(seconds: 5),
        ),
      );
      final dist = Geolocator.distanceBetween(pos.latitude, pos.longitude, vLat, vLng);
      if (mounted) {
        setState(() {
          _distanceMeters = dist;
        });
      }
    } catch (_) {
      // Ignored
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _handleBarcodeDetected(BarcodeCapture capture) async {
    if (_isProcessing || _isViewingGuide) return;

    final barcodes = capture.barcodes;
    if (barcodes.isEmpty) return;

    final rawValue = barcodes.first.rawValue;
    if (rawValue == null || rawValue.trim().isEmpty) return;

    final qrStr = rawValue.trim();

    // Client-side Validation: Tránh quét nhầm mã Check-in và Check-out
    if (widget.isCheckin && qrStr.startsWith('CANI_CHECKOUT:')) {
      setState(() => _isProcessing = true);
      await _showMismatchDialog(
        title: 'Mã QR Không Hợp Lệ',
        message: 'Bạn đang chọn điểm danh vào ca, nhưng mã vừa quét là mã điểm danh kết ca. Vui lòng quét đúng mã QR vào ca do Ban tổ chức cung cấp!',
      );
      return;
    }

    if (!widget.isCheckin && qrStr.startsWith('CANI_CHECKIN:')) {
      setState(() => _isProcessing = true);
      await _showMismatchDialog(
        title: 'Mã QR Không Hợp Lệ',
        message: 'Bạn đang chọn điểm danh kết ca, nhưng mã vừa quét là mã điểm danh vào ca. Vui lòng quét đúng mã QR kết ca do Ban tổ chức cung cấp!',
      );
      return;
    }

    setState(() {
      _isProcessing = true;
    });

    try {
      // 1. Tạm dừng scanner
      await _controller.stop();

      // 2. Lấy tọa độ GPS thực tế của thiết bị
      double? lat;
      double? lng;
      try {
        final pos = await Geolocator.getCurrentPosition(
          locationSettings: const LocationSettings(
            accuracy: LocationAccuracy.high,
            timeLimit: Duration(seconds: 8),
          ),
        );
        lat = pos.latitude;
        lng = pos.longitude;
      } catch (_) {
        // Fallback nếu không kịp bắt GPS
      }

      // 3. Gửi API đối soát điểm danh
      final repo = ref.read(proposalRepositoryProvider);
      AttendanceCheckResult result;
      if (widget.isCheckin) {
        result = await repo.checkin(
          assignmentId: widget.assignment.assignmentId,
          qrContent: rawValue.trim(),
          lat: lat,
          lng: lng,
        );
      } else {
        result = await repo.checkout(
          assignmentId: widget.assignment.assignmentId,
          qrContent: rawValue.trim(),
          lat: lat,
          lng: lng,
          proofImageUrl: widget.proofImageUrl,
        );
      }

      ref.invalidate(assignmentsListProvider);
      ref.invalidate(incomeSummaryProvider);

      if (!mounted) return;

      // 4. Hiển thị Dialog kết quả thành công
      await showDialog<String>(
        context: context,
        barrierDismissible: false,
        builder: (ctx) => AlertDialog(
          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
          title: Row(
            children: [
              Container(
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(
                  color: widget.isCheckin ? Colors.green.shade50 : Colors.teal.shade50,
                  shape: BoxShape.circle,
                ),
                child: Icon(
                  widget.isCheckin ? Icons.check_circle : Icons.verified,
                  color: widget.isCheckin ? Colors.green : Colors.teal,
                  size: 28,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Text(
                  widget.isCheckin ? 'Điểm danh vào ca thành công' : 'Điểm danh kết ca thành công',
                  style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 18),
                ),
              ),
            ],
          ),
          content: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                widget.assignment.eventName,
                style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 15),
              ),
              const SizedBox(height: 4),
              Text(
                widget.assignment.jobType,
                style: TextStyle(color: Colors.blue.shade800, fontWeight: FontWeight.w600, fontSize: 13),
              ),
              const Divider(height: 20),
              Text(result.message, style: const TextStyle(fontSize: 13, height: 1.4)),
              const SizedBox(height: 10),
              if (lat != null && lng != null)
                Row(
                  children: [
                    const Icon(Icons.gps_fixed, size: 14, color: Colors.grey),
                    const SizedBox(width: 4),
                    Text(
                      'Tọa độ điểm danh: ${lat.toStringAsFixed(4)}, ${lng.toStringAsFixed(4)}',
                      style: const TextStyle(fontSize: 11, color: Colors.grey),
                    ),
                  ],
                ),
              if (!widget.isCheckin && result.hoursWorked != null) ...[
                const SizedBox(height: 8),
                Container(
                  padding: const EdgeInsets.all(10),
                  decoration: BoxDecoration(
                    color: Colors.amber.shade50,
                    borderRadius: BorderRadius.circular(10),
                    border: Border.all(color: Colors.amber.shade300),
                  ),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      const Text('Tổng số giờ làm việc:', style: TextStyle(fontWeight: FontWeight.bold, fontSize: 12)),
                      Text(
                        '${result.hoursWorked!.toStringAsFixed(1)} giờ',
                        style: TextStyle(fontWeight: FontWeight.bold, color: Colors.amber.shade900, fontSize: 14),
                      ),
                    ],
                  ),
                ),
              ],
            ],
          ),
          actions: [
            if (!widget.isCheckin)
              FilledButton.icon(
                onPressed: () => Navigator.pop(ctx, 'SUMMARY'),
                icon: const Icon(Icons.emoji_events_rounded, size: 18),
                label: const Text('Xem tổng kết ca'),
              )
            else
              FilledButton(
                onPressed: () => Navigator.pop(ctx, 'DONE'),
                child: const Text('Xác nhận & Hoàn tất'),
              ),
          ],
        ),
      );
      if (!mounted) return;
      if (!widget.isCheckin) {
        ShiftAssignmentItem latestAssignment = widget.assignment;
        try {
          final updatedList = await ref.read(assignmentsListProvider.future);
          final idx = updatedList.indexWhere((a) => a.assignmentId == widget.assignment.assignmentId);
          if (idx != -1) {
            latestAssignment = updatedList[idx];
          }
        } catch (_) {}
        if (!mounted) return;
        Navigator.pushReplacement(
          context,
          MaterialPageRoute(
            builder: (_) => ShiftCompletionSummaryScreen(
              assignment: latestAssignment,
              checkoutHoursWorked: result.hoursWorked,
            ),
          ),
        );
      } else {
        Navigator.pop(context, true);
      }
    } catch (e) {
      if (!mounted) return;
      final errorMsg = AppErrorFormatter.format(
        e,
        fallback: 'Không thể xác thực điểm danh. Vui lòng thử lại.',
      );
      await showDialog(
        context: context,
        builder: (ctx) => AlertDialog(
          title: const Row(
            children: [
              Icon(Icons.error_outline, color: Colors.red),
              SizedBox(width: 8),
              Text('Lỗi điểm danh'),
            ],
          ),
          content: Text(errorMsg),
          actions: [
            TextButton(
              onPressed: () {
                Navigator.pop(ctx);
                setState(() {
                  _isProcessing = false;
                });
                _controller.start();
              },
              child: const Text('Thử lại'),
            ),
          ],
        ),
      );
    }
  }

  Future<void> _showMismatchDialog({required String title, required String message}) async {
    await _controller.stop();
    if (!mounted) return;
    final cani = Theme.of(context).cani;
    await showDialog(
      context: context,
      barrierDismissible: false,
      builder: (ctx) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
        title: Row(
          children: [
            const Icon(Icons.warning_amber_rounded, color: Colors.orange, size: 28),
            const SizedBox(width: 10),
            Expanded(child: Text(title, style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 17))),
          ],
        ),
        content: Text(message, style: const TextStyle(fontSize: 13.5, height: 1.45)),
        actions: [
          ElevatedButton(
            onPressed: () {
              Navigator.pop(ctx);
              setState(() => _isProcessing = false);
              _controller.start();
            },
            style: ElevatedButton.styleFrom(
              backgroundColor: cani.brand,
              foregroundColor: Colors.white,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
            ),
            child: const Text('Quét Lại'),
          ),
        ],
      ),
    );
  }

  Future<void> _openAttendanceGuide() async {
    if (_isProcessing || _isViewingGuide) return;

    _isViewingGuide = true;
    final wasRunning = _controller.value.isRunning;
    try {
      if (wasRunning) await _controller.stop();
      if (!mounted || ModalRoute.of(context)?.isCurrent != true) return;
      await Navigator.of(context).push<void>(
        MaterialPageRoute(
          builder: (_) => const WorkerGuideArticleScreen(
            guide: workerAttendanceGuide,
          ),
        ),
      );
    } finally {
      _isViewingGuide = false;
      if (mounted && wasRunning && ModalRoute.of(context)?.isCurrent == true) {
        await _controller.start();
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final title = widget.isCheckin ? 'Quét QR Điểm Danh Vào Ca' : 'Quét QR Điểm Danh Kết Ca';
    final cani = Theme.of(context).cani;

    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        backgroundColor: Colors.black,
        foregroundColor: Colors.white,
        title: Text(title, style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 16)),
        actions: [
          IconButton(
            tooltip: 'Xem hướng dẫn điểm danh',
            icon: const Icon(Icons.help_outline_rounded),
            onPressed: _isProcessing ? null : _openAttendanceGuide,
          ),
          IconButton(
            icon: Icon(_isFlashOn ? Icons.flash_on : Icons.flash_off),
            onPressed: () async {
              await _controller.toggleTorch();
              setState(() {
                _isFlashOn = !_isFlashOn;
              });
            },
          ),
          IconButton(
            icon: const Icon(Icons.flip_camera_ios),
            onPressed: () => _controller.switchCamera(),
          ),
        ],
      ),
      body: Stack(
        children: [
          // 1. Camera View Scanner
          MobileScanner(
            controller: _controller,
            onDetect: _handleBarcodeDetected,
          ),

          // Banner Cảnh báo khoảng cách GPS Geofence
          Positioned(
            top: 16,
            left: 16,
            right: 16,
            child: Column(
              children: [
                if (_distanceMeters != null)
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
                    decoration: BoxDecoration(
                      color: _distanceMeters! > 200
                          ? cani.danger.withValues(alpha: 0.92)
                          : cani.success.withValues(alpha: 0.92),
                      borderRadius: BorderRadius.circular(14),
                      boxShadow: const [
                        BoxShadow(color: Colors.black38, blurRadius: 8, offset: Offset(0, 3)),
                      ],
                    ),
                    child: Row(
                      children: [
                        Icon(
                          _distanceMeters! > 200 ? Icons.warning_amber_rounded : Icons.check_circle_outline,
                          color: Colors.white,
                          size: 20,
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            _distanceMeters! > 200
                                ? 'Cảnh báo: Bạn đang cách địa điểm ${_distanceMeters! >= 1000 ? "${(_distanceMeters! / 1000).toStringAsFixed(1)}km" : "${_distanceMeters!.toInt()}m"} (vượt quá 200m). Hãy đến gần sự kiện để điểm danh!'
                                : 'Vị trí hợp lệ: Đang ở trong bán kính sự kiện (${_distanceMeters!.toInt()}m)',
                            style: const TextStyle(color: Colors.white, fontSize: 11.5, fontWeight: FontWeight.bold),
                          ),
                        ),
                      ],
                    ),
                  ),
                if (widget.proofImageUrl != null) ...[
                  const SizedBox(height: 6),
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
                    decoration: BoxDecoration(
                      color: cani.brand.withValues(alpha: 0.92),
                      borderRadius: BorderRadius.circular(20),
                    ),
                    child: const Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Icon(Icons.image_outlined, color: Colors.white, size: 14),
                        SizedBox(width: 6),
                        Text(
                          'Đã đính kèm ảnh bằng chứng nghiệm thu',
                          style: TextStyle(color: Colors.white, fontSize: 11, fontWeight: FontWeight.bold),
                        ),
                      ],
                    ),
                  ),
                ],
              ],
            ),
          ),

          // 2. Scanner Overlay & Bounding Box (CANi Brand)
          Center(
            child: Container(
              width: 268,
              height: 268,
              decoration: BoxDecoration(
                border: Border.all(
                  color: widget.isCheckin ? cani.accent : cani.brand,
                  width: 2.5,
                ),
                borderRadius: BorderRadius.circular(22),
                boxShadow: [
                  BoxShadow(
                    color: (widget.isCheckin ? cani.accent : cani.brand).withValues(alpha: 0.28),
                    blurRadius: 22,
                    spreadRadius: 2,
                  ),
                ],
              ),
              child: Stack(
                children: [
                  Positioned(
                    top: 12,
                    left: 12,
                    right: 12,
                    child: Container(
                      padding: const EdgeInsets.symmetric(vertical: 5, horizontal: 10),
                      decoration: BoxDecoration(
                        color: Colors.black.withValues(alpha: 0.65),
                        borderRadius: BorderRadius.circular(10),
                      ),
                      child: Text(
                        widget.isCheckin ? 'Đưa mã QR của Ban tổ chức vào khung' : 'Đưa mã QR kết thúc ca vào khung',
                        textAlign: TextAlign.center,
                        style: const TextStyle(color: Colors.white, fontSize: 11.5, fontWeight: FontWeight.w700),
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),

          // 3. Thông tin ca làm việc ở phía dưới
          Positioned(
            left: 20,
            right: 20,
            bottom: 36,
            child: Container(
              padding: const EdgeInsets.all(16),
              decoration: BoxDecoration(
                color: const Color(0xFF0F172A).withValues(alpha: 0.9),
                borderRadius: BorderRadius.circular(18),
                border: Border.all(color: Colors.white.withValues(alpha: 0.14)),
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 3),
                        decoration: BoxDecoration(
                          color: widget.isCheckin ? cani.success : cani.brand,
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Text(
                          widget.isCheckin ? 'VÀO CA' : 'KẾT CA',
                          style: const TextStyle(color: Colors.white, fontWeight: FontWeight.w800, fontSize: 10.5, letterSpacing: 0.4),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: Text(
                          widget.assignment.eventName,
                          style: const TextStyle(color: Colors.white, fontWeight: FontWeight.bold, fontSize: 14),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 6),
                  Text(
                    'Ca: ${widget.assignment.jobType} | ${widget.assignment.venueAddress}',
                    style: const TextStyle(color: Colors.white70, fontSize: 12),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                  ),
                  if (_isProcessing) ...[
                    const SizedBox(height: 12),
                    const Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        SizedBox(width: 16, height: 16, child: CircularProgressIndicator(color: Colors.white, strokeWidth: 2)),
                        SizedBox(width: 10),
                        Text('Đang xác thực tọa độ GPS & ghi nhận ca...', style: TextStyle(color: Colors.white, fontSize: 12)),
                      ],
                    ),
                  ],
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}
