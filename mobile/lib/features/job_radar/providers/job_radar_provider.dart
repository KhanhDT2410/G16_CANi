import 'dart:async';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:geolocator/geolocator.dart';

import 'package:cani/core/storage/worker_session_cache.dart';
import 'package:cani/features/auth/providers/auth_provider.dart';
import 'package:cani/features/job_proposals/data/proposal_repository.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_radar/data/job_radar_repository.dart';
import 'package:cani/features/job_radar/models/job_radar_models.dart';

class JobRadarState {
  final bool isOnline;
  final bool isLoading;
  final bool hasLoadedShifts;
  final double userLat;
  final double userLng;
  final double searchRadiusKm;
  final List<NearbyShiftItem> nearbyShifts;
  final NearbyShiftItem? selectedShift;
  final String? errorMessage;
  final String? radarLoadError;
  final bool isRadarView;
  final bool isRealLocation;
  final bool usingPreferenceLocation;
  final double? preferredLat;
  final double? preferredLng;
  final String? preferredAddress;
  final double? gpsLat;
  final double? gpsLng;

  const JobRadarState({
    this.isOnline = false,
    this.isLoading = false,
    this.hasLoadedShifts = false,
    this.userLat = 21.0285,
    this.userLng = 105.8542,
    this.searchRadiusKm = 15.0,
    this.nearbyShifts = const [],
    this.selectedShift,
    this.errorMessage,
    this.radarLoadError,
    this.isRadarView = true,
    this.isRealLocation = false,
    this.usingPreferenceLocation = false,
    this.preferredLat,
    this.preferredLng,
    this.preferredAddress,
    this.gpsLat,
    this.gpsLng,
  });

  bool get hasPreferredLocation => preferredLat != null && preferredLng != null;

  JobRadarState copyWith({
    bool? isOnline,
    bool? isLoading,
    bool? hasLoadedShifts,
    double? userLat,
    double? userLng,
    double? searchRadiusKm,
    List<NearbyShiftItem>? nearbyShifts,
    NearbyShiftItem? selectedShift,
    bool clearSelectedShift = false,
    String? errorMessage,
    String? radarLoadError,
    bool clearRadarLoadError = false,
    bool? isRadarView,
    bool? isRealLocation,
    bool? usingPreferenceLocation,
    double? preferredLat,
    double? preferredLng,
    String? preferredAddress,
    double? gpsLat,
    double? gpsLng,
  }) {
    return JobRadarState(
      isOnline: isOnline ?? this.isOnline,
      isLoading: isLoading ?? this.isLoading,
      hasLoadedShifts: hasLoadedShifts ?? this.hasLoadedShifts,
      userLat: userLat ?? this.userLat,
      userLng: userLng ?? this.userLng,
      searchRadiusKm: searchRadiusKm ?? this.searchRadiusKm,
      nearbyShifts: nearbyShifts ?? this.nearbyShifts,
      selectedShift: clearSelectedShift ? null : (selectedShift ?? this.selectedShift),
      errorMessage: errorMessage,
      radarLoadError: clearRadarLoadError ? null : (radarLoadError ?? this.radarLoadError),
      isRadarView: isRadarView ?? this.isRadarView,
      isRealLocation: isRealLocation ?? this.isRealLocation,
      usingPreferenceLocation: usingPreferenceLocation ?? this.usingPreferenceLocation,
      preferredLat: preferredLat ?? this.preferredLat,
      preferredLng: preferredLng ?? this.preferredLng,
      preferredAddress: preferredAddress ?? this.preferredAddress,
      gpsLat: gpsLat ?? this.gpsLat,
      gpsLng: gpsLng ?? this.gpsLng,
    );
  }
}

final jobRadarProvider = StateNotifierProvider<JobRadarNotifier, JobRadarState>((ref) {
  final repo = ref.watch(jobRadarRepositoryProvider);
  final proposalRepo = ref.watch(proposalRepositoryProvider);
  return JobRadarNotifier(repo, proposalRepo, ref);
});

class JobRadarNotifier extends StateNotifier<JobRadarState> {
  final JobRadarRepository _repo;
  final ProposalRepository _proposalRepo;
  final Ref _ref;
  bool _isTogglingStatus = false;
  bool _hasUserToggledOnline = false;
  int _scanRequestSeq = 0;
  String? _inFlightScanKey;
  Future<void>? _inFlightScanFuture;
  final Set<String> _dismissedShiftIds = <String>{};

  JobRadarNotifier(this._repo, this._proposalRepo, this._ref) : super(const JobRadarState()) {
    initLocationAndScan();
    _ref.listen<AuthState>(authStateProvider, (previous, next) {
      if (previous?.user?.id != next.user?.id) {
        _hasUserToggledOnline = false;
        _invalidateInFlightScans();
        if (!next.isAuthenticated) {
          state = const JobRadarState();
        } else {
          initLocationAndScan();
        }
      }
    });
  }

  WorkerSessionCache get _cache => _ref.read(workerSessionCacheProvider);
  String? get _currentUserId => _ref.read(authStateProvider).user?.id;

  Future<void> _hydrateRadarPrefsFromCache() async {
    final userId = _currentUserId;
    if (userId == null || userId.isEmpty) return;
    final cached = await _cache.readRadarPrefs(userId);
    if (!mounted || cached == null) return;
    final hasCachedPrefCenter =
        cached.preferredLat != null && cached.preferredLng != null;
    state = state.copyWith(
      isOnline: _hasUserToggledOnline ? state.isOnline : cached.isOnline,
      searchRadiusKm: cached.searchRadiusKm,
      preferredLat: cached.preferredLat,
      preferredLng: cached.preferredLng,
      preferredAddress: cached.preferredAddress,
      isRadarView: cached.isRadarView,
      userLat: hasCachedPrefCenter ? cached.preferredLat! : state.userLat,
      userLng: hasCachedPrefCenter ? cached.preferredLng! : state.userLng,
      usingPreferenceLocation:
          hasCachedPrefCenter ? true : state.usingPreferenceLocation,
    );
  }

  void _persistRadarPrefs() {
    final userId = _currentUserId;
    if (userId == null || userId.isEmpty) return;
    unawaited(
      _cache.saveRadarPrefs(
        userId,
        CachedRadarPrefs(
          isOnline: state.isOnline,
          searchRadiusKm: state.searchRadiusKm,
          preferredLat: state.preferredLat,
          preferredLng: state.preferredLng,
          preferredAddress: state.preferredAddress,
          isRadarView: state.isRadarView,
        ),
      ),
    );
  }

  String _buildScanKey(double lat, double lng, double radiusKm) =>
      '${lat.toStringAsFixed(6)},${lng.toStringAsFixed(6)},${radiusKm.toStringAsFixed(2)}';

  void _invalidateInFlightScans() {
    _scanRequestSeq++;
    _inFlightScanKey = null;
    _inFlightScanFuture = null;
  }

  /// Khởi tạo: khôi phục nhanh cache cục bộ, sau đó đồng bộ Preferences & vị trí GPS thực tế
  Future<void> initLocationAndScan({bool preferGpsCenter = false}) async {
    await _hydrateRadarPrefsFromCache();
    if (!mounted) return;
    state = state.copyWith(isLoading: true, errorMessage: null, clearRadarLoadError: true);

    WorkerPreferencesModel? prefs;
    try {
      prefs = await _proposalRepo.fetchPreferences();
      state = state.copyWith(
        searchRadiusKm: prefs.maxDistanceKm > 0 ? prefs.maxDistanceKm : state.searchRadiusKm,
        isOnline: _hasUserToggledOnline ? state.isOnline : (prefs.isOnline ?? state.isOnline),
        preferredLat: prefs.baseLat,
        preferredLng: prefs.baseLng,
        preferredAddress: prefs.baseAddress,
      );
      _persistRadarPrefs();
    } catch (_) {
      // Bỏ qua nếu chưa lấy được preferences
    }

    final hasPrefCenter =
        (prefs?.baseLat != null && prefs?.baseLng != null) ||
        (state.preferredLat != null && state.preferredLng != null);
    final resolvedPrefLat = prefs?.baseLat ?? state.preferredLat;
    final resolvedPrefLng = prefs?.baseLng ?? state.preferredLng;
    if (!preferGpsCenter && hasPrefCenter && resolvedPrefLat != null && resolvedPrefLng != null) {
      state = state.copyWith(
        userLat: resolvedPrefLat,
        userLng: resolvedPrefLng,
        usingPreferenceLocation: true,
      );
      _invalidateInFlightScans();
      // Quét ca ngay lập tức theo tọa độ ưu tiên thay vì chờ GPS timeout 10 giây
      unawaited(scanNearbyShifts(force: true));
      // Cập nhật tọa độ GPS thực tế ở chế độ chạy nền mà không đổi tâm tìm kiếm
      unawaited(_resolveGpsPosition(updateSearchCenter: false, hasPrefCenter: true));
      return;
    }

    await _resolveGpsPosition(updateSearchCenter: true, hasPrefCenter: hasPrefCenter);
    await scanNearbyShifts(force: true);
  }

  Future<void> _resolveGpsPosition({
    required bool updateSearchCenter,
    required bool hasPrefCenter,
  }) async {
    try {
      final serviceEnabled = await Geolocator.isLocationServiceEnabled().timeout(
        const Duration(seconds: 3),
        onTimeout: () => false,
      );
      if (!serviceEnabled) {
        if (updateSearchCenter || !hasPrefCenter) {
          if (mounted) {
            state = state.copyWith(
              errorMessage: 'GPS trên điện thoại đang tắt. Vui lòng bật Định vị vị trí.',
            );
          }
        }
        return;
      }

      LocationPermission permission = await Geolocator.checkPermission().timeout(
        const Duration(seconds: 3),
        onTimeout: () => LocationPermission.denied,
      );
      if (permission == LocationPermission.denied) {
        permission = await Geolocator.requestPermission();
        if (permission == LocationPermission.denied) {
          if (updateSearchCenter || !hasPrefCenter) {
            if (mounted) {
              state = state.copyWith(
                errorMessage: 'Ứng dụng cần quyền vị trí để quét các việc làm quanh bạn.',
              );
            }
          }
          return;
        }
      }

      if (permission == LocationPermission.deniedForever) {
        if (updateSearchCenter || !hasPrefCenter) {
          if (mounted) {
            state = state.copyWith(
              errorMessage: 'Quyền vị trí bị từ chối vĩnh viễn. Vui lòng cấp quyền trong Cài đặt.',
            );
          }
        }
        return;
      }

      final position = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(
          accuracy: LocationAccuracy.medium,
          timeLimit: Duration(seconds: 6),
        ),
      );
      if (!mounted) return;

      state = state.copyWith(
        gpsLat: position.latitude,
        gpsLng: position.longitude,
        isRealLocation: true,
      );

      if (updateSearchCenter || !hasPrefCenter) {
        final centerChanged = state.userLat != position.latitude ||
            state.userLng != position.longitude ||
            state.usingPreferenceLocation;
        state = state.copyWith(
          userLat: position.latitude,
          userLng: position.longitude,
          usingPreferenceLocation: false,
        );
        if (centerChanged) {
          _invalidateInFlightScans();
        }
      }
    } catch (e) {
      if ((updateSearchCenter || !hasPrefCenter) && mounted) {
        state = state.copyWith(
          errorMessage: 'Không lấy được vị trí GPS chính xác. Vui lòng thử lại.',
        );
      }
    }
  }

  /// Chuyển đổi tâm bản đồ giữa Khu vực ưu tiên (Preferences) và Vị trí GPS hiện tại
  Future<void> switchCenterMode({required bool usePreference}) async {
    if (usePreference && state.preferredLat != null && state.preferredLng != null) {
      state = state.copyWith(
        userLat: state.preferredLat!,
        userLng: state.preferredLng!,
        usingPreferenceLocation: true,
        clearSelectedShift: true,
      );
      _invalidateInFlightScans();
      await scanNearbyShifts(force: true);
    } else if (!usePreference) {
      _invalidateInFlightScans();
      await initLocationAndScan(preferGpsCenter: true);
    }
  }

  /// Tải lại tiêu chí tìm việc (Preferences) và quét lại Radar + cập nhật đề xuất tức thì
  Future<void> reloadPreferences() async {
    try {
      final prefs = await _proposalRepo.fetchPreferences();
      final hasPrefCenter = prefs.baseLat != null && prefs.baseLng != null;
      state = state.copyWith(
        searchRadiusKm: prefs.maxDistanceKm > 0 ? prefs.maxDistanceKm : state.searchRadiusKm,
        isOnline: prefs.isOnline ?? state.isOnline,
        preferredLat: prefs.baseLat,
        preferredLng: prefs.baseLng,
        preferredAddress: prefs.baseAddress,
        userLat: hasPrefCenter ? prefs.baseLat! : state.userLat,
        userLng: hasPrefCenter ? prefs.baseLng! : state.userLng,
        usingPreferenceLocation: hasPrefCenter ? true : state.usingPreferenceLocation,
        clearSelectedShift: true,
      );
      _persistRadarPrefs();
      _invalidateInFlightScans();
      await scanNearbyShifts(force: true);
      _ref.invalidate(proposalsListProvider);
    } catch (_) {}
  }

  /// Nút GPS Recenter: Lấy lại vị trí GPS thực tế và chuyển tâm sang GPS
  Future<void> refreshCurrentLocation() async {
    _invalidateInFlightScans();
    await initLocationAndScan(preferGpsCenter: true);
  }

  Future<void> toggleOnlineStatus() async {
    if (_isTogglingStatus) return;
    _isTogglingStatus = true;
    _hasUserToggledOnline = true;
    final prevStatus = state.isOnline;
    final nextStatus = !prevStatus;
    state = state.copyWith(isOnline: nextStatus, errorMessage: null);
    try {
      final confirmedStatus = await _repo.setOnlineStatus(
        isOnline: nextStatus,
        lat: state.usingPreferenceLocation ? state.preferredLat : (state.gpsLat ?? state.userLat),
        lng: state.usingPreferenceLocation ? state.preferredLng : (state.gpsLng ?? state.userLng),
      );
      if (mounted) {
        state = state.copyWith(
          isOnline: confirmedStatus,
          nearbyShifts: confirmedStatus ? state.nearbyShifts : const [],
          clearSelectedShift: !confirmedStatus,
          errorMessage: null,
        );
        _persistRadarPrefs();
      }
      if (confirmedStatus) {
        await scanNearbyShifts(force: true);
        _ref.invalidate(proposalsListProvider);
      } else {
        _invalidateInFlightScans();
        _ref.invalidate(proposalsListProvider);
      }
    } catch (e) {
      final cleanError = e.toString().replaceFirst('Exception: ', '').trim();
      if (mounted) {
        state = state.copyWith(
          isOnline: prevStatus,
          errorMessage: cleanError.isNotEmpty ? cleanError : 'Không thể cập nhật trạng thái nhận việc',
        );
      }
    } finally {
      _isTogglingStatus = false;
    }
  }

  Future<void> setRadius(double radiusKm) async {
    if (state.searchRadiusKm == radiusKm) return;
    state = state.copyWith(searchRadiusKm: radiusKm);
    _persistRadarPrefs();
    _invalidateInFlightScans();
    await scanNearbyShifts(force: true);
  }

  void toggleRadarView() {
    state = state.copyWith(isRadarView: !state.isRadarView);
    _persistRadarPrefs();
  }

  void selectShift(NearbyShiftItem? shift) {
    if (shift == null) {
      state = state.copyWith(clearSelectedShift: true);
    } else {
      state = state.copyWith(selectedShift: shift);
    }
  }

  void clearSelectedShift() {
    state = state.copyWith(clearSelectedShift: true);
  }

  /// Xóa ngay ca đã nhận/ứng tuyển khỏi bản đồ & danh sách Job Radar để không hiện trùng trước khi API đồng bộ xong.
  void removeShiftFromRadar(String shiftId) {
    if (shiftId.isEmpty) return;
    final updatedShifts = state.nearbyShifts
        .where((s) => s.shiftId != shiftId)
        .toList();
    final shouldClearSelection = state.selectedShift?.shiftId == shiftId;
    if (updatedShifts.length == state.nearbyShifts.length && !shouldClearSelection) {
      return;
    }
    state = state.copyWith(
      nearbyShifts: updatedShifts,
      clearSelectedShift: shouldClearSelection,
    );
  }

  /// Từ chối / bỏ qua một ca trên Radar trong phiên hiện tại.
  void dismissShiftFromRadar(String shiftId) {
    if (shiftId.isEmpty) return;
    _dismissedShiftIds.add(shiftId);
    removeShiftFromRadar(shiftId);
  }

  Future<void> scanNearbyShifts({bool silent = false, bool force = false}) {
    final reqKey = _buildScanKey(state.userLat, state.userLng, state.searchRadiusKm);
    if (!force && _inFlightScanKey == reqKey && _inFlightScanFuture != null) {
      return _inFlightScanFuture!;
    }

    final mySeq = ++_scanRequestSeq;
    _inFlightScanKey = reqKey;
    final future = _performScanNearbyShifts(
      mySeq: mySeq,
      reqKey: reqKey,
      lat: state.userLat,
      lng: state.userLng,
      radiusKm: state.searchRadiusKm,
      silent: silent,
    );
    _inFlightScanFuture = future;
    return future;
  }

  Future<void> _performScanNearbyShifts({
    required int mySeq,
    required String reqKey,
    required double lat,
    required double lng,
    required double radiusKm,
    required bool silent,
  }) async {
    if (!state.isOnline) {
      if (mounted) {
        state = state.copyWith(
          isLoading: false,
          hasLoadedShifts: true,
          nearbyShifts: const [],
          clearSelectedShift: true,
          clearRadarLoadError: true,
        );
      }
      return;
    }
    if (!silent) {
      state = state.copyWith(isLoading: true, clearRadarLoadError: true);
    }
    try {
      final rawShifts = await _repo.getNearbyShifts(
        lat: lat,
        lng: lng,
        radiusKm: radiusKm,
      );
      if (!mounted || mySeq != _scanRequestSeq) return;
      if (!state.isOnline) {
        state = state.copyWith(
          isLoading: false,
          hasLoadedShifts: true,
          nearbyShifts: const [],
          clearSelectedShift: true,
          clearRadarLoadError: true,
        );
        return;
      }

      final shifts = rawShifts
          .where((s) => !_dismissedShiftIds.contains(s.shiftId))
          .where((s) => s.emergency)
          .toList();

      NearbyShiftItem? resolvedSelection;
      var clearSelection = false;
      final currentSelection = state.selectedShift;
      if (currentSelection != null) {
        final matchIdx = shifts.indexWhere((s) => s.shiftId == currentSelection.shiftId);
        if (matchIdx >= 0) {
          resolvedSelection = shifts[matchIdx];
        } else {
          clearSelection = true;
        }
      }

      state = state.copyWith(
        isLoading: false,
        hasLoadedShifts: true,
        nearbyShifts: shifts,
        selectedShift: resolvedSelection,
        clearSelectedShift: clearSelection,
        clearRadarLoadError: true,
      );
    } catch (e) {
      if (!mounted || mySeq != _scanRequestSeq) return;
      var clean = e.toString().trim();
      if (clean.startsWith('Exception: ')) {
        clean = clean.substring(11).trim();
      } else if (clean.startsWith('DioException')) {
        clean = 'Không thể kết nối đến máy chủ tìm việc.';
      }
      state = state.copyWith(
        isLoading: false,
        hasLoadedShifts: true,
        radarLoadError: clean.isNotEmpty ? clean : 'Không thể kết nối đến máy chủ tìm việc.',
      );
    } finally {
      if (_inFlightScanKey == reqKey && mySeq == _scanRequestSeq) {
        _inFlightScanKey = null;
        _inFlightScanFuture = null;
      }
    }
  }
}
