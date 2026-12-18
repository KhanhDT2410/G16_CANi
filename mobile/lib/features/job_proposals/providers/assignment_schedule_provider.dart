import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../data/proposal_repository.dart';
import '../models/proposal_models.dart';

final assignmentScheduleProvider = Provider.autoDispose((ref) {
  final assignments =
      ref.watch(assignmentsListProvider).valueOrNull ??
      ref.watch(cachedAssignmentsProvider) ??
      const <ShiftAssignmentItem>[];
  final now = DateTime.now();
  final historyCutoff = now.subtract(const Duration(days: 7));
  final active = <ShiftAssignmentItem>[];
  final history = <ShiftAssignmentItem>[];
  DateTime? nextEnd;

  for (final assignment in assignments) {
    if (assignment.isUpcomingOrInProgressAt(now)) {
      active.add(assignment);
      if (!assignment.hasCheckedIn &&
          (nextEnd == null || assignment.endTime.isBefore(nextEnd))) {
        nextEnd = assignment.endTime;
      }
    } else if (!assignment.endTime.isBefore(historyCutoff)) {
      history.add(assignment);
    }
  }

  // A shift with no check-in stops being upcoming when its scheduled end passes.
  if (nextEnd != null) {
    final timer = Timer(nextEnd.difference(now), ref.invalidateSelf);
    ref.onDispose(timer.cancel);
  }

  active.sort((a, b) => a.startTime.compareTo(b.startTime));
  history.sort((a, b) => b.startTime.compareTo(a.startTime));
  return (active: active, history: history);
});
