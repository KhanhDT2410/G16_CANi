import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

import 'package:cani/core/storage/worker_session_cache.dart';
import 'package:cani/features/ekyc/providers/ekyc_provider.dart';
import 'package:cani/features/ekyc/screens/ekyc_verification_screen.dart';
import 'package:cani/features/skill_verification/screens/worker_settings_screen.dart';

enum _GoogleStep { identity, preferences, complete }

/// Continues Google setup after the worker has filled in their basic profile.
class GoogleWorkerOnboarding extends ConsumerStatefulWidget {
  const GoogleWorkerOnboarding({
    super.key,
    required this.userId,
    required this.child,
  });

  final String userId;
  final Widget child;

  @override
  ConsumerState<GoogleWorkerOnboarding> createState() =>
      _GoogleWorkerOnboardingState();
}

class _GoogleWorkerOnboardingState
    extends ConsumerState<GoogleWorkerOnboarding> {
  static const _storage = FlutterSecureStorage();
  _GoogleStep? _step;
  bool _savingProgress = false;

  String get _progressKey => 'cani_google_onboarding_${widget.userId}';

  @override
  void initState() {
    super.initState();
    _restoreProgress();
  }

  Future<void> _restoreProgress() async {
    final repository = ref.read(ekycRepositoryProvider);
    String? saved;
    try {
      saved = await _storage.read(key: _progressKey);
    } catch (_) {
      // The current session can continue if device storage is unavailable.
    }
    if (!mounted) return;

    final step = switch (saved) {
      'complete' => _GoogleStep.complete,
      'preferences' => _GoogleStep.preferences,
      'identity' => _GoogleStep.identity,
      _ => await _resolveStepFromEkycCacheOrServer(repository),
    };
    if (!mounted) return;
    if (saved == null && (step == _GoogleStep.identity || step == _GoogleStep.complete)) {
      await _saveProgress(step);
    }
    if (mounted) setState(() => _step = step);
  }

  Future<_GoogleStep> _resolveStepFromEkycCacheOrServer(dynamic repository) async {
    final cached = await ref.read(workerSessionCacheProvider).readEkycStatus(widget.userId);
    if (cached?.isApproved == true || ref.read(ekycProvider).result?.isApproved == true) {
      return _GoogleStep.complete;
    }
    return (await repository.getMyEkycStatus())?.isApproved == true
        ? _GoogleStep.complete
        : _GoogleStep.identity;
  }

  Future<void> _saveProgress(_GoogleStep step) async {
    try {
      await _storage.write(key: _progressKey, value: step.name);
    } catch (_) {
      // The current session can continue if device storage is unavailable.
    }
  }

  Future<void> _advanceTo(_GoogleStep step) async {
    if (_savingProgress) return;
    _savingProgress = true;
    await _saveProgress(step);
    if (!mounted) return;
    setState(() {
      _savingProgress = false;
      _step = step;
    });
  }

  @override
  Widget build(BuildContext context) => switch (_step) {
    null => const Scaffold(body: Center(child: CircularProgressIndicator())),
    _GoogleStep.identity => EkycVerificationScreen(
      isOnboarding: true,
      onGoogleOnboardingContinue: () => _advanceTo(_GoogleStep.preferences),
    ),
    _GoogleStep.preferences => WorkerSettingsScreen(
      isOnboarding: true,
      onGoogleOnboardingComplete: () => _advanceTo(_GoogleStep.complete),
    ),
    _GoogleStep.complete => widget.child,
  };
}
