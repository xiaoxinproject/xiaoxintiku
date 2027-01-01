import 'package:flutter_test/flutter_test.dart';
import 'package:xiaoxintiku_flutter/services/lan_transfer_service.dart';

void main() {
  group('HotspotShareInfo', () {
    test('round-trips XXTWIFI token accurately', () {
      const origin = HotspotShareInfo(
        ssid: 'AndroidShare_1021',
        password: 'pass-1234',
        host: '192.168.43.1',
        port: 8989,
        bankCount: 3,
        questionCount: 120,
      );
      final encoded = origin.encode();
      expect(encoded.startsWith('XXTWIFI:'), isTrue);

      final parsed = HotspotShareInfo.tryParse('  $encoded\n');
      expect(parsed, isNotNull);
      expect(parsed!.ssid, origin.ssid);
      expect(parsed.password, origin.password);
      expect(parsed.host, origin.host);
      expect(parsed.port, origin.port);
      expect(parsed.bankCount, origin.bankCount);
      expect(parsed.questionCount, origin.questionCount);
      expect(parsed.bundleUrl, 'http://192.168.43.1:8989/bundle.xxt');
    });

    test('parses direct http URL for same-WiFi fallback', () {
      final parsed = HotspotShareInfo.tryParse('http://192.168.1.25:9090/bundle.xxt');
      expect(parsed, isNotNull);
      expect(parsed!.ssid, isEmpty);
      expect(parsed.password, isEmpty);
      expect(parsed.host, '192.168.1.25');
      expect(parsed.port, 9090);
      expect(parsed.baseUrl, 'http://192.168.1.25:9090');
    });

    test('rejects empty or malformed input', () {
      expect(HotspotShareInfo.tryParse(''), isNull);
      expect(HotspotShareInfo.tryParse('XXTWIFI:!!!not-base64!!!'), isNull);
      expect(HotspotShareInfo.tryParse('ftp://example.com'), isNull);
    });
  });
}
