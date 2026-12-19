import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/skill_verification/data/skill_verification_repository.dart';
import 'package:cani/features/skill_verification/models/skill_models.dart';
import 'package:cani/features/skill_verification/widgets/skill_hub_theme.dart';
import 'package:cani/features/skill_verification/widgets/dynamic_skill_matrix.dart';
import 'package:cani/features/skill_verification/widgets/declare_skills_sheet.dart';
import 'package:cani/features/skill_verification/widgets/hero_tier_card.dart';

void main() {
  testWidgets('Tier 3 skills are excluded from the self-declaration picker', (tester) async {
    final dio = Dio();
    addTearDown(dio.close);
    dio.interceptors.add(InterceptorsWrapper(onRequest: (request, handler) {
      final data = switch (request.path) {
        '/v1/workers/skills/taxonomy' => [
          {'skillId': 'reception', 'name': 'Lễ tân / Check-in'},
          {'skillId': 'barista', 'name': 'Pha chế'},
        ],
        '/v1/workers/skills/my-skills' => [
          {'skillId': 'reception', 'skillName': 'Lễ tân / Check-in',
            'verificationTier': 'PLATFORM_PROVEN', 'selfDeclared': false},
        ],
        _ => <Object>[],
      };
      handler.resolve(Response(requestOptions: request, data: {'data': data}));
    }));
    await tester.pumpWidget(ProviderScope(
      overrides: [
        skillVerificationRepositoryProvider.overrideWithValue(SkillVerificationRepository(dio)),
      ],
      child: const MaterialApp(home: Scaffold(body: DeclareSkillsSheet())),
    ));
    await tester.pumpAndSettle();
    expect(find.text('Lễ tân / Check-in'), findsNothing);
    expect(find.widgetWithText(ChoiceChip, 'Pha chế'), findsOneWidget);
  });

  testWidgets('Shows shift-earned points and keeps a Tier 3 self-declaration visible', (tester) async {
    final proven = WorkerSkillItem.fromJson({
      'skillId': 'barista',
      'skillName': 'Pha chế',
      'proficiency': 'ADVANCED',
      'verificationTier': 'PLATFORM_PROVEN',
      'selfDeclared': true,
    });
    const experience = WorkerSkillPointModel(
      id: 'point-1',
      skillId: 'reception',
      jobType: 'Lễ tân / Check-in',
      spVerify: 0,
      spExperience: 20,
      spRating: 0,
      totalSp: 20,
      tier: 'STARTER',
      totalShiftsCompleted: 1,
      avgRating: 0,
    );
    await tester.pumpWidget(MaterialApp(home: Scaffold(body: DynamicSkillMatrix(
      mySkills: [proven],
      skillPoints: const [experience],
      onDeclareSkills: () => fail('Viewing experience should not start declaration'),
      onStartAiVerification: () {},
    ))));
    // Bề mặt thẻ chính chỉ hiển thị 2 trục (Hạng thật + Mức xác minh), không hiện proficiency gây mâu thuẫn
    expect(find.text('Tự khai báo · Nâng cao'), findsNothing);
    expect(find.text('Đã chứng minh qua ca làm'), findsOneWidget);
    expect(find.text('Hạng Khởi đầu'), findsNWidgets(2));
    expect(find.text('Tích lũy từ ca làm'), findsOneWidget);
    expect(find.text('Khai báo lại'), findsNothing);

    // Kiểm tra sheet chi tiết của kỹ năng tự khai vẫn hiển thị "Mức tự đánh giá: Nâng cao"
    final provenCard = find.ancestor(
      of: find.text('Pha chế'),
      matching: find.byType(Row),
    ).first;
    await tester.tap(find.descendant(of: provenCard, matching: find.text('Xem tiến trình')));
    await tester.pumpAndSettle();
    expect(find.text('Mức tự đánh giá:'), findsOneWidget);
    expect(find.text('Nâng cao'), findsOneWidget);
    await tester.tap(find.text('Đóng'));
    await tester.pumpAndSettle();

    // Kiểm tra thẻ kỹ năng tích lũy từ ca làm dùng cùng layout chuẩn và mở được tiến trình
    final earnedCard = find.ancestor(
      of: find.text('Lễ tân / Check-in'),
      matching: find.byType(Row),
    ).first;
    await tester.tap(find.descendant(of: earnedCard, matching: find.text('Xem tiến trình')));
    await tester.pumpAndSettle();
    expect(find.text('Tiến trình kỹ năng: Lễ tân / Check-in'), findsOneWidget);
    expect(find.text('20 điểm (1 ca hoàn thành, +20 điểm/ca)'), findsOneWidget);
  });

  testWidgets('HeroTierCard aligns displayed rank with top skill SP threshold', (tester) async {
    const points = [
      WorkerSkillPointModel(
        id: 'sp-a',
        jobType: 'Phục vụ bàn',
        spVerify: 25,
        spExperience: 20,
        spRating: 0,
        totalSp: 45,
        tier: 'STARTER',
        totalShiftsCompleted: 1,
        avgRating: 0,
      ),
      WorkerSkillPointModel(
        id: 'sp-b',
        jobType: 'Lễ tân / Check-in',
        spVerify: 25,
        spExperience: 40,
        spRating: 15,
        totalSp: 80,
        tier: 'STARTER',
        totalShiftsCompleted: 2,
        avgRating: 5.0,
        ratingCount: 1,
      ),
    ];

    final top = SkillHubColors.resolveTopSkillPoint(points)!;
    expect(top.jobType, 'Lễ tân / Check-in');
    expect(top.totalSp, 80);

    await tester.pumpWidget(MaterialApp(
      home: Scaffold(
        body: HeroTierCard(
          totalSp: top.totalSp,
          currentTier: top.tier,
          topSkillName: top.jobType,
        ),
      ),
    ));

    expect(find.text('Hạng Khởi đầu'), findsOneWidget);
    expect(find.text('Dẫn đầu: Lễ tân / Check-in'), findsOneWidget);
    expect(find.text('Tiến độ lên Hạng Đồng'), findsOneWidget);
    expect(find.text('80 / 100 điểm kỹ năng'), findsOneWidget);
  });

  test('Certificate upload sends JPEG, PNG and PDF MIME types and waits for AI', () async {
    final requests = <RequestOptions>[];
    final dio = Dio(BaseOptions(receiveTimeout: const Duration(seconds: 10)));
    addTearDown(dio.close);
    dio.interceptors.add(InterceptorsWrapper(onRequest: (request, handler) {
      requests.add(request);
      handler.resolve(Response(
        requestOptions: request,
        data: {'data': {'id': 'verification-id', 'status': 'VERIFICATION_FAILED'}},
      ));
    }));
    final repository = SkillVerificationRepository(dio);
    final formats = {
      'bang-cap.JPG': 'image/jpeg',
      'chung-chi.png': 'image/png',
      'chung-chi.pdf': 'application/pdf',
    };
    for (final file in formats.entries) {
      final outcome = await repository.submitVerification(
        fileBytes: Uint8List.fromList([1, 2, 3]),
        fileName: file.key,
      );
      expect(outcome.isTempFailure, isTrue);
      final upload = requests.last;
      final attachment = (upload.data as FormData).files.single.value;
      expect(attachment.filename, file.key);
      expect(attachment.contentType.toString(), file.value);
      expect(upload.receiveTimeout, const Duration(seconds: 100));
    }
    await repository.retryVerification('verification-id');
    expect(requests.last.path, endsWith('/verification-id/retry'));
    expect(requests.last.receiveTimeout, const Duration(seconds: 100));
  });

  test('Certificate upload normalizes WebP image saved with .png extension to image/webp', () async {
    final requests = <RequestOptions>[];
    final dio = Dio();
    addTearDown(dio.close);
    dio.interceptors.add(InterceptorsWrapper(onRequest: (request, handler) {
      requests.add(request);
      handler.resolve(Response(
        requestOptions: request,
        data: {'data': {'id': 'verification-webp', 'status': 'APPROVED'}},
      ));
    }));
    final repository = SkillVerificationRepository(dio);
    final webpBytes = Uint8List.fromList('RIFF\x24\x00\x00\x00WEBPVP8 '.codeUnits);

    final outcome = await repository.submitVerification(
      fileBytes: webpBytes,
      fileName: 'mhd1204.png',
    );

    expect(outcome.isApproved, isTrue);
    final attachment = (requests.single.data as FormData).files.single.value;
    expect(attachment.filename, 'mhd1204.webp');
    expect(attachment.contentType.toString(), 'image/webp');
  });

  group('Skill System V3 - SkillHubColors mapping & hierarchy', () {
    test('Maps all 7 backend SkillTier ranks into 3 Vietnamese development levels cleanly', () {
      expect(SkillHubColors.getDevelopmentLevelLabel('STARTER'), 'Mới bắt đầu');
      expect(SkillHubColors.getDevelopmentLevelLabel('BRONZE'), 'Mới bắt đầu');

      expect(SkillHubColors.getDevelopmentLevelLabel('SILVER'), 'Có kinh nghiệm');
      expect(SkillHubColors.getDevelopmentLevelLabel('GOLD'), 'Có kinh nghiệm');
      expect(SkillHubColors.getDevelopmentLevelLabel('PLATINUM'), 'Có kinh nghiệm');

      expect(SkillHubColors.getDevelopmentLevelLabel('DIAMOND'), 'Thành thạo');
      expect(SkillHubColors.getDevelopmentLevelLabel('MASTER'), 'Thành thạo');
    });

    test('Formats all 7 backend SkillTier rank titles in Vietnamese without raw enum codes', () {
      expect(SkillHubColors.getTierTitle('STARTER'), 'Khởi đầu');
      expect(SkillHubColors.getTierTitle('BRONZE'), 'Đồng');
      expect(SkillHubColors.getTierTitle('SILVER'), 'Bạc');
      expect(SkillHubColors.getTierTitle('GOLD'), 'Vàng');
      expect(SkillHubColors.getTierTitle('PLATINUM'), 'Bạch kim');
      expect(SkillHubColors.getTierTitle('DIAMOND'), 'Kim cương');
      expect(SkillHubColors.getTierTitle('MASTER'), 'Tinh anh');
      expect(SkillHubColors.getDevelopmentAndTierLabel('GOLD'), 'Có kinh nghiệm (Vàng)');
    });

    test('Maps VerificationTier labels independently of SkillTier', () {
      expect(SkillHubColors.getVerificationTierLabel('SELF_DECLARED'), 'Tự khai báo');
      expect(SkillHubColors.getVerificationTierLabel('AI_DOCUMENT'), 'Đã xác thực tài liệu');
      expect(
        SkillHubColors.getVerificationTierLabel('PLATFORM_PROVEN'),
        'Đã chứng minh qua ca làm',
      );
    });

    test('resolveHighestTier returns highest SkillTier regardless of item order', () {
      const spStarter = WorkerSkillPointModel(
        id: 'sp-1',
        jobType: 'Phát tờ rơi',
        spVerify: 0,
        spExperience: 20,
        spRating: 0,
        totalSp: 20,
        tier: 'STARTER',
        totalShiftsCompleted: 1,
        avgRating: 0.0,
      );
      const spDiamond = WorkerSkillPointModel(
        id: 'sp-2',
        jobType: 'Phục vụ bàn',
        spVerify: 50,
        spExperience: 400,
        spRating: 270,
        totalSp: 720,
        tier: 'DIAMOND',
        totalShiftsCompleted: 20,
        avgRating: 4.9,
      );
      const spSilver = WorkerSkillPointModel(
        id: 'sp-3',
        jobType: 'Lễ tân',
        spVerify: 25,
        spExperience: 100,
        spRating: 95,
        totalSp: 220,
        tier: 'SILVER',
        totalShiftsCompleted: 5,
        avgRating: 4.7,
      );

      expect(SkillHubColors.resolveHighestTier([spStarter, spDiamond, spSilver]), 'DIAMOND');
      expect(SkillHubColors.resolveHighestTier(const []), 'STARTER');
    });
  });

  group('Skill System V3 - Models parsing & anti-fake rating guards', () {
    test('WorkerSkillPointModel.fromJson parses skillId, ratingCount and defaults avgRating to 0.0 (never fake 5.0)', () {
      final unrated = WorkerSkillPointModel.fromJson({
        'id': 'wsp-1',
        'skillId': '11111111-1111-1111-1111-111111111111',
        'jobType': 'Phục vụ bàn',
        'spVerify': 25,
        'spExperience': 20,
        'totalSp': 45,
        'tier': 'STARTER',
        'totalShiftsCompleted': 1,
      });

      expect(unrated.skillId, '11111111-1111-1111-1111-111111111111');
      expect(unrated.ratingCount, 0);
      expect(unrated.avgRating, 0.0);
      expect(unrated.hasRealRating, isFalse);

      final rated = WorkerSkillPointModel.fromJson({
        'id': 'wsp-2',
        'skillId': '22222222-2222-2222-2222-222222222222',
        'jobType': 'Pha chế',
        'spVerify': 50,
        'spExperience': 60,
        'spRating': 90,
        'totalSp': 200,
        'tier': 'SILVER',
        'totalShiftsCompleted': 3,
        'avgRating': 4.85,
        'ratingCount': 2,
      });

      expect(rated.ratingCount, 2);
      expect(rated.avgRating, 4.85);
      expect(rated.hasRealRating, isTrue);
    });

    test('WorkerSkillItem.tierBadgeLabel reflects expired AI certificate cleanly', () {
      final expiredAi = WorkerSkillItem.fromJson({
        'id': 'ws-1',
        'skillId': '33333333-3333-3333-3333-333333333333',
        'skillName': 'Bảo vệ sự kiện',
        'verificationTier': 'AI_DOCUMENT',
        'verificationStatus': 'APPROVED',
        'isExpired': true,
      });
      expect(expiredAi.tierBadgeLabel, 'Chứng chỉ hết hạn');

      final activeProven = WorkerSkillItem.fromJson({
        'id': 'ws-2',
        'skillId': '44444444-4444-4444-4444-444444444444',
        'skillName': 'Phục vụ bàn',
        'verificationTier': 'PLATFORM_PROVEN',
        'verificationStatus': 'APPROVED',
        'isExpired': false,
      });
      expect(activeProven.tierBadgeLabel, 'Đã chứng minh qua ca làm');
    });

    test('JobProposalItem.fromJson parses performed skill, matched skills and recommendationReasonVi', () {
      final proposal = JobProposalItem.fromJson({
        'proposalId': 'prop-1',
        'shiftId': 'shift-1',
        'eventId': 'event-1',
        'eventName': 'Gala Dinner 2026',
        'venueAddress': 'Quận 1, TP.HCM',
        'jobType': 'Phục vụ tiệc',
        'description': 'Phục vụ bàn VIP',
        'startTime': '2026-12-01T08:00:00Z',
        'endTime': '2026-12-01T12:00:00Z',
        'performedSkillId': '55555555-5555-5555-5555-555555555555',
        'performedSkillName': 'Phục vụ bàn',
        'requiredSkillNames': ['Phục vụ bàn'],
        'preferredSkillNames': ['Tiếng Anh giao tiếp'],
        'matchedSkillNames': ['Phục vụ bàn'],
        'recommendationReasonVi': 'Kỹ năng đã xác thực phù hợp với ca (Phục vụ bàn)',
        'hourlyWage': 60000,
        'allowance': 20000,
        'totalEstimatedPay': 260000,
        'matchScore': 92.5,
        'status': 'PENDING',
      });

      expect(proposal.performedSkillId, '55555555-5555-5555-5555-555555555555');
      expect(proposal.performedSkillName, 'Phục vụ bàn');
      expect(proposal.requiredSkillNames, ['Phục vụ bàn']);
      expect(proposal.preferredSkillNames, ['Tiếng Anh giao tiếp']);
      expect(proposal.matchedSkillNames, ['Phục vụ bàn']);
      expect(proposal.recommendationReasonVi, contains('Kỹ năng đã xác thực'));
    });

    test('SkillVerificationResult classifies failureCode flags cleanly for Step 3 button routing', () {
      final unsupported = SkillVerificationResult.fromJson({
        'id': 'ver-1',
        'workerId': 'w-1',
        'jobType': 'Pha chế',
        'status': 'REJECTED',
        'verificationSource': 'UNSUPPORTED_SOURCE',
        'failureCode': 'UNSUPPORTED_SOURCE',
        'routingReason': 'CANi chưa hỗ trợ tra cứu chứng chỉ của đơn vị này',
      });
      expect(unsupported.isUnsupportedIssuer, isTrue);
      expect(unsupported.isTempFailure, isFalse);
      expect(unsupported.isSelfDeclaredCv, isFalse);
      expect(unsupported.isEkycRequired, isFalse);

      final cvResult = SkillVerificationResult.fromJson({
        'id': 'ver-2',
        'workerId': 'w-1',
        'jobType': 'Pha chế',
        'status': 'REJECTED',
        'verificationSource': 'UNSUPPORTED_SOURCE',
        'failureCode': 'CV_SELF_DECLARED',
        'routingReason': 'Tài liệu là CV tự khai',
      });
      expect(cvResult.isSelfDeclaredCv, isTrue);
      expect(cvResult.isUnsupportedIssuer, isFalse);

      final tempFail = SkillVerificationResult.fromJson({
        'id': 'ver-3',
        'workerId': 'w-1',
        'jobType': 'Pha chế',
        'status': 'VERIFICATION_FAILED',
        'failureCode': 'TEMPORARY_FAILURE',
      });
      expect(tempFail.isTempFailure, isTrue);
      expect(tempFail.isUnsupportedIssuer, isFalse);

      final ekycReq = SkillVerificationResult.fromJson({
        'id': 'ver-4',
        'workerId': 'w-1',
        'jobType': 'Pha chế',
        'status': 'REJECTED',
        'failureCode': 'EKYC_REQUIRED',
      });
      expect(ekycReq.isEkycRequired, isTrue);
      expect(ekycReq.isUnsupportedIssuer, isFalse);
    });
  });
}
