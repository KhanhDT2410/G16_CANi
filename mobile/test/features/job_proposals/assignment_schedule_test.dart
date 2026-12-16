import 'package:cani/features/job_proposals/data/proposal_repository.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_proposals/providers/assignment_schedule_provider.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  test(
    'Only upcoming and still open shifts contribute to the job count',
    () async {
      final now = DateTime.now();
      ShiftAssignmentItem assignment(
        String id, {
        String status = 'CONFIRMED',
        String? attendanceStatus,
        String? shiftStatus,
        bool ended = false,
        bool checkedOut = false,
      }) => ShiftAssignmentItem(
        assignmentId: id,
        shiftId: id,
        eventId: 'event',
        eventName: 'Triển lãm công nghệ',
        venueAddress: 'Trung tâm hội nghị',
        jobType: 'Pha chế',
        startTime: ended
            ? now.subtract(const Duration(hours: 2))
            : now.add(const Duration(minutes: 30)),
        endTime: ended ? now : now.add(const Duration(hours: 1)),
        hourlyWage: 60000,
        totalPay: 120000,
        status: status,
        attendanceStatus: attendanceStatus,
        shiftStatus: shiftStatus,
        checkoutTime: checkedOut ? now : null,
        declaredAmount: 0,
      );

      final items = [
        assignment('upcoming'),
        assignment(
          'waiting-for-checkout',
          status: 'CHECKED_IN',
          shiftStatus: 'COMPLETED',
          ended: true,
        ),
        assignment('cancelled', status: 'CANCELLED'),
        assignment('cancelled-shift', shiftStatus: 'CANCELLED'),
        assignment('absent', status: 'NO_SHOW'),
        assignment('absent-attendance', attendanceStatus: 'NO_SHOW'),
        assignment('ended-without-checkin', ended: true),
        assignment('shift-closed-early', shiftStatus: 'COMPLETED'),
        assignment('completed', status: 'COMPLETED'),
        assignment('checked-out', checkedOut: true),
        assignment('checked-out-attendance', attendanceStatus: 'CHECKED_OUT'),
      ];
      final container = ProviderContainer(
        overrides: [assignmentsListProvider.overrideWith((_) async => items)],
      );
      addTearDown(container.dispose);
      final subscription = container.listen(
        assignmentScheduleProvider,
        (_, _) {},
      );
      addTearDown(subscription.close);
      await container.read(assignmentsListProvider.future);

      final schedule = subscription.read();
      expect(
        schedule.active.map((a) => a.assignmentId),
        unorderedEquals(['upcoming', 'waiting-for-checkout']),
      );
      expect(schedule.history.length, items.length - schedule.active.length);
    },
  );
}
