import 'package:flutter_test/flutter_test.dart';
import 'package:xiaoxintiku_flutter/services/cloze_parser.dart';

void main() {
  group('ClozeParser', () {
    test('parses cloze with and without hint', () {
      const input = 'FSRS 默认保留率为 {{c1::0.90::保留率}}，属于 {{c2::DSR}} 模型。';
      final segs = ClozeParser.parse(input);
      final clozes = segs.where((e) => e.isCloze).toList();
      expect(clozes.length, 2);
      expect(clozes[0].text, '0.90');
      expect(clozes[0].hint, '保留率');
      expect(clozes[1].text, 'DSR');
      expect(ClozeParser.stripCloze(input), 'FSRS 默认保留率为 0.90，属于 DSR 模型。');
    });

    test('wraps and removes cloze cleanly', () {
      const raw = '水在标准大气压下的沸点是100摄氏度。';
      final wrapped = ClozeParser.wrapPhrase(raw, '100摄氏度', hint: '温度');
      expect(wrapped, contains('{{c1::100摄氏度::温度}}'));
      final restored = ClozeParser.removeClozeAt(wrapped, 0);
      expect(restored, raw);
    });
  });
}
