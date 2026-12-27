import 'package:flutter_test/flutter_test.dart';
import 'package:xiaoxintiku_flutter/models/models.dart';
import 'package:xiaoxintiku_flutter/services/fsrs_scheduler.dart';

void main() {
  group('FsrsScheduler', () {
    test('retrievability at t=s equals ~0.9', () {
      final r = FsrsScheduler.retrievability(5.0, 5.0);
      expect(r, closeTo(0.9, 0.001));
    });

    test('exam countdown caps max interval', () {
      final now = DateTime(2026, 12, 1).millisecondsSinceEpoch;
      const cfg = FsrsConfig(desiredRetention: 0.9, maxInterval: 365, examDate: '2026-12-11');
      final iv = FsrsScheduler.nextIntervalDays(200.0, cfg, nowMs: now);
      expect(iv, lessThanOrEqualTo(8));
    });

    test('leech flag turns true after threshold lapses', () {
      const cfg = FsrsConfig(leechThreshold: 4);
      var item = FsrsScheduler.createNew('b1', 'q1', cfg, nowMs: 1000);
      for (int i = 0; i < 3; i++) {
        item = FsrsScheduler.review(item, 1, cfg, nowMs: 1000 + (i + 1) * FsrsScheduler.dayMs);
      }
      expect(item.lapses, 4);
      expect(item.isLeech, isTrue);
    });
  });
}
