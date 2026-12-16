import 'package:cani/features/ekyc/providers/ekyc_provider.dart';
import 'package:cani/features/job_proposals/data/proposal_repository.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_radar/providers/job_radar_provider.dart';
import 'package:cani/features/job_radar/widgets/job_radar_proposals_sheet.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

class JobRadarProposalPresenter extends ConsumerStatefulWidget {
  const JobRadarProposalPresenter({super.key});

  @override
  ConsumerState<JobRadarProposalPresenter> createState() =>
      _JobRadarProposalPresenterState();
}

class _JobRadarProposalPresenterState
    extends ConsumerState<JobRadarProposalPresenter> {
  final _announcedIds = <String>{};

  @override
  Widget build(BuildContext context) {
    final isCurrent = ModalRoute.isCurrentOf(context) ?? false;
    final approved = ref.watch(
      ekycProvider.select((s) => s.result?.isApproved ?? false),
    );
    final online = ref.watch(jobRadarProvider.select((s) => s.isOnline));
    if (!isCurrent || !approved || !online) return const SizedBox.shrink();

    final proposals = ref.watch(proposalsListProvider).asData?.value;
    if (proposals?.any(
          (p) =>
              !_announcedIds.contains(p.proposalId) &&
              p.isActiveAt(DateTime.now()),
        ) ??
        false) {
      WidgetsBinding.instance.addPostFrameCallback((_) => _showLatest());
    }

    return const SizedBox.shrink();
  }

  void _showLatest() {
    if (!mounted ||
        !(ModalRoute.of(context)?.isCurrent ?? false) ||
        !ref.read(jobRadarProvider).isOnline ||
        !(ref.read(ekycProvider).result?.isApproved ?? false)) {
      return;
    }
    final now = DateTime.now();
    final proposals =
        ref.read(proposalsListProvider).asData?.value ??
        const <JobProposalItem>[];
    final unseen = proposals
        .where(
          (p) => !_announcedIds.contains(p.proposalId) && p.isActiveAt(now),
        )
        .toList();
    if (unseen.isEmpty) return;

    // The API orders proposals newest-first. Keep the rest of a batch in the list.
    _announcedIds.addAll(unseen.map((p) => p.proposalId));
    showJobRadarProposalDetails(context, ref, unseen.first);
  }
}
