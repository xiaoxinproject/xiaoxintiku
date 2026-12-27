import 'dart:convert';
import 'dart:typed_data';
import 'package:flutter_test/flutter_test.dart';
import 'package:xiaoxintiku_flutter/models/models.dart';
import 'package:xiaoxintiku_flutter/services/xxt_archive.dart';

void main() {
  group('XxtArchiveService', () {
    test('roundtrip .xxt v2 preserves banks, four-state flags and SHA-256', () {
      final bank = QuestionBank(
        id: 'b_test',
        title: '测试题库',
        createdAt: 100,
        updatedAt: 200,
        questions: const [
          Question(
            id: 'q1',
            type: QuestionType.singleChoice,
            stem: '1+1=?',
            options: ['1', '2', '3', '4'],
            answerIndices: [1],
            flags: FourStateFlags(favorite: true, important: true),
          ),
        ],
      );

      final bytes = XxtArchiveService.exportBackupV2(
        banks: [bank],
        bankSets: const [],
        wrongItems: const {},
        records: const [],
      );

      final res = XxtArchiveService.importBytes(bytes);
      expect(res.sourceFormat, 'xxt-v2');
      expect(res.checksumValid, isTrue);
      expect(res.banks.length, 1);
      expect(res.banks.first.questions.first.flags.favorite, isTrue);
      expect(res.banks.first.questions.first.flags.important, isTrue);
    });

    test('imports legacy xiaoxin_quiz_backup.json format', () {
      final legacy = jsonEncode({
        'banks': [
          {
            'id': 'legacy_1',
            'title': '旧版题库',
            'questions': [
              {'type': 'SINGLE_CHOICE', 'stem': '旧题', 'options': ['A', 'B'], 'answerIndex': 0}
            ],
          }
        ]
      });
      final res = XxtArchiveService.importBytes(Uint8List.fromList(utf8.encode(legacy)));
      expect(res.sourceFormat, 'legacy-json');
      expect(res.banks.length, 1);
      expect(res.banks.first.questions.first.answerIndices, [0]);
    });
  });
}
