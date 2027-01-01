import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';
import 'package:flutter/services.dart';
import 'package:flutter_blue_plus/flutter_blue_plus.dart';
import 'package:http/http.dart' as http;
import 'package:permission_handler/permission_handler.dart';
import '../models/models.dart';
import 'xxt_archive.dart';
import 'package:flutter/foundation.dart';

/// 局域网快传连接信息（发送端开启热点后生成，接收端解析后自动连接热点）
class HotspotShareInfo {
  final String ssid;
  final String password;
  final String host;
  final int port;
  final int bankCount;
  final int questionCount;

  const HotspotShareInfo({
    required this.ssid,
    required this.password,
    required this.host,
    required this.port,
    this.bankCount = 0,
    this.questionCount = 0,
  });

  String get baseUrl => 'http://$host:$port';
  String get bundleUrl => '$baseUrl/bundle.xxt';
  String get infoUrl => '$baseUrl/info';

  /// 紧凑口令编码，方便跨设备复制粘贴
  String encode() {
    final jsonStr = jsonEncode({
      's': ssid,
      'p': password,
      'h': host,
      'o': port,
      'b': bankCount,
      'q': questionCount,
    });
    return 'XXTWIFI:${base64UrlEncode(utf8.encode(jsonStr))}';
  }

  static HotspotShareInfo? tryParse(String raw) {
    final trimmed = raw.trim();
    if (trimmed.isEmpty) return null;
    if (trimmed.startsWith('XXTWIFI:')) {
      try {
        final b64 = trimmed.substring('XXTWIFI:'.length).trim();
        final normalized = base64Url.normalize(b64);
        final decoded =
            jsonDecode(utf8.decode(base64Url.decode(normalized))) as Map<String, dynamic>;
        final ssid = (decoded['s'] as String?) ?? '';
        final password = (decoded['p'] as String?) ?? '';
        final host = (decoded['h'] as String?) ?? '192.168.43.1';
        final port = (decoded['o'] as num?)?.toInt() ?? 8989;
        final bankCount = (decoded['b'] as num?)?.toInt() ?? 0;
        final questionCount = (decoded['q'] as num?)?.toInt() ?? 0;
        if (host.isEmpty) return null;
        return HotspotShareInfo(
          ssid: ssid,
          password: password,
          host: host,
          port: port,
          bankCount: bankCount,
          questionCount: questionCount,
        );
      } catch (_) {
        return null;
      }
    }
    // 兼容直接粘贴 http://ip:port 或 http://ip:port/bundle.xxt（同一 Wi-Fi 模式）
    final uri = Uri.tryParse(trimmed);
    if (uri != null &&
        (uri.scheme == 'http' || uri.scheme == 'https') &&
        uri.host.isNotEmpty) {
      return HotspotShareInfo(
        ssid: '',
        password: '',
        host: uri.host,
        port: uri.hasPort ? uri.port : 80,
      );
    }
    return null;
  }
}

class HotspotStartResult {
  final bool ok;
  final String ssid;
  final String password;
  final String gatewayHint;
  final String error;

  const HotspotStartResult({
    required this.ok,
    this.ssid = '',
    this.password = '',
    this.gatewayHint = '192.168.43.1',
    this.error = '',
  });
}

/// 局域网 Wi-Fi 快传服务：
/// 1. 发送端优先开启原生本地热点（Local-Only Hotspot），再启动内置 HTTP 服务（/、/info、/bundle.xxt）。
/// 2. 接收端解析连接口令后，自动调用原生 WifiNetworkSpecifier 连接热点并拉取题库包。
class LanTransferService {
  static const MethodChannel _channel =
      MethodChannel('com.xiaoxintiku.flutter/wifi_hotspot');

  HttpServer? _server;
  Uint8List _bundleBytes = Uint8List(0);
  int _bankCount = 0;
  int _questionCount = 0;
  int downloadCount = 0;
  String? activeHost;
  int? activePort;
  String activeSsid = '';
  String activePassword = '';
  bool hotspotActive = false;
  String lastHotspotError = '';

  /// 申请发送端开启热点与蓝牙握手所需的运行时权限
  static Future<void> requestSenderPermissions() async {
    try {
      await [
        Permission.nearbyWifiDevices,
        Permission.locationWhenInUse,
        Permission.bluetoothAdvertise,
        Permission.bluetoothConnect,
      ].request();
    } catch (e) { debugPrint('[lan_transfer_service] $e'); }
  }

  /// 申请接收端扫描蓝牙与连接热点所需的运行时权限
  static Future<void> requestReceiverPermissions() async {
    try {
      await [
        Permission.bluetoothScan,
        Permission.bluetoothConnect,
        Permission.nearbyWifiDevices,
        Permission.locationWhenInUse,
      ].request();
    } catch (e) { debugPrint('[lan_transfer_service] $e'); }
  }

  static const String bleServiceUuid = '0000ffe0-0000-1000-8000-00805f9b34fb';
  static const String hotspotCharUuid = '0000ffe2-0000-1000-8000-00805f9b34fb';
  bool beaconActive = false;

  /// 开启 BLE 热点口令广播（发送端在启动热点后调用，让接收端免手动输入口令）
  static Future<bool> startHotspotBeacon(String token) async {
    try {
      final ok = await _channel.invokeMethod<bool>(
        'startHotspotBeacon',
        {'token': token},
      );
      return ok == true;
    } catch (_) {
      return false;
    }
  }

  static Future<void> stopHotspotBeacon() async {
    try {
      await _channel.invokeMethod('stopHotspotBeacon');
    } catch (e) { debugPrint('[lan_transfer_service] $e'); }
  }

  /// 接收端通过 BLE 自动扫描发送端并读取 FFE2 特征值上的 XXTWIFI 口令
  static Future<HotspotShareInfo?> scanAndReadHotspotToken({
    Duration timeout = const Duration(seconds: 12),
    void Function(String status)? onStatus,
  }) async {
    await requestReceiverPermissions();
    onStatus?.call('正在通过蓝牙搜索发送端…');
    final completer = Completer<BluetoothDevice?>();
    StreamSubscription<List<ScanResult>>? sub;

    try {
      await FlutterBluePlus.stopScan();
    } catch (e) { debugPrint('[lan_transfer_service] $e'); }

    sub = FlutterBluePlus.scanResults.listen((results) {
      if (completer.isCompleted) return;
      for (final r in results) {
        final uuids = r.advertisementData.serviceUuids
            .map((u) => u.toString().toLowerCase())
            .toList();
        final name = (r.device.platformName.isNotEmpty
                ? r.device.platformName
                : r.advertisementData.advName)
            .toUpperCase();
        final matchUuid = uuids.any((u) => u.contains('ffe0'));
        final matchName = name.contains('XXT') || name.contains('小新');
        if (matchUuid || matchName) {
          completer.complete(r.device);
          break;
        }
      }
    });

    try {
      await FlutterBluePlus.startScan(timeout: timeout);
      final device = await completer.future.timeout(timeout, onTimeout: () => null);
      if (device == null) {
        return null;
      }
      try {
        await FlutterBluePlus.stopScan();
      } catch (e) { debugPrint('[lan_transfer_service] $e'); }

      onStatus?.call('已发现发送端，正在通过蓝牙读取热点口令…');
      await device.connect(timeout: const Duration(seconds: 8));
      try {
        final services = await device.discoverServices();
        for (final svc in services) {
          if (!svc.uuid.toString().toLowerCase().contains('ffe0')) continue;
          for (final ch in svc.characteristics) {
            if (!ch.uuid.toString().toLowerCase().contains('ffe2')) continue;
            final bytes = await ch.read();
            final raw = utf8.decode(bytes, allowMalformed: true).trim();
            final info = HotspotShareInfo.tryParse(raw);
            if (info != null) {
              return info;
            }
          }
        }
      } finally {
        try {
          await device.disconnect();
        } catch (e) { debugPrint('[lan_transfer_service] $e'); }
      }
      return null;
    } finally {
      await sub.cancel();
      try {
        await FlutterBluePlus.stopScan();
      } catch (e) { debugPrint('[lan_transfer_service] $e'); }
    }
  }


  bool get isRunning => _server != null;

  String? get baseUrl =>
      (activeHost != null && activePort != null) ? 'http://$activeHost:$activePort' : null;

  HotspotShareInfo? get currentShareInfo {
    if (activeHost == null || activePort == null) return null;
    return HotspotShareInfo(
      ssid: activeSsid,
      password: activePassword,
      host: activeHost!,
      port: activePort!,
      bankCount: _bankCount,
      questionCount: _questionCount,
    );
  }

  /// 调用安卓原生接口开启临时本地热点
  static Future<HotspotStartResult> startNativeHotspot() async {
    try {
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>('startHotspot');
      if (res == null) {
        return const HotspotStartResult(ok: false, error: '未收到热点启动结果');
      }
      final ok = res['ok'] == true;
      return HotspotStartResult(
        ok: ok,
        ssid: (res['ssid'] as String?) ?? '',
        password: (res['password'] as String?) ?? '',
        gatewayHint: (res['gatewayHint'] as String?) ?? '192.168.43.1',
        error: (res['error'] as String?) ?? '',
      );
    } catch (e) {
      return HotspotStartResult(ok: false, error: '$e');
    }
  }

  static Future<void> stopNativeHotspot() async {
    try {
      await _channel.invokeMethod('stopHotspot');
    } catch (e) { debugPrint('[lan_transfer_service] $e'); }
  }

  /// 接收端自动连接到发送端热点
  static Future<({bool ok, String error})> connectNativeHotspot({
    required String ssid,
    required String password,
  }) async {
    try {
      await requestReceiverPermissions();
      final res = await _channel.invokeMethod<Map<dynamic, dynamic>>(
        'connectToHotspot',
        {'ssid': ssid, 'password': password},
      );
      if (res == null) {
        return (ok: false, error: '未收到连接结果');
      }
      return (
        ok: res['ok'] == true,
        error: (res['error'] as String?) ?? '',
      );
    } catch (e) {
      return (ok: false, error: '$e');
    }
  }

  static Future<void> disconnectNativeHotspot() async {
    try {
      await _channel.invokeMethod('disconnectHotspot');
    } catch (e) { debugPrint('[lan_transfer_service] $e'); }
  }

  /// 通过原生绑定热点的 Network 下载，避免 Android 切到无外网热点后 HTTP 仍走移动数据
  static Future<Uint8List> fetchOverHotspot(String url) async {
    try {
      final res = await _channel.invokeMethod<Uint8List>('fetchUrl', {'url': url});
      if (res == null || res.isEmpty) {
        throw Exception('从热点下载题库失败');
      }
      return res;
    } on PlatformException catch (e) {
      throw Exception((e.message?.isNotEmpty == true) ? e.message! : '从热点下载题库失败');
    }
  }

  /// 探测本机首选 IPv4 地址（优先热点网段 192.168.43.x / 192.168.49.x，其次普通内网）
  static Future<String> detectLocalIp({String fallback = '127.0.0.1'}) async {
    try {
      final interfaces = await NetworkInterface.list(
        type: InternetAddressType.IPv4,
        includeLoopback: false,
      );
      String? hotspotIp;
      String? apIfaceIp;
      String? lanIp;
      const ignoredPrefixes = ['rmnet', 'ccmni', 'pdp', 'wwan', 'cell', 'tun', 'ppp', 'dummy'];
      for (final iface in interfaces) {
        final name = iface.name.toLowerCase();
        if (ignoredPrefixes.any(name.startsWith)) continue;
        final isApIface = name.startsWith('ap') ||
            name.contains('softap') ||
            name.contains('swlan') ||
            name.contains('p2p') ||
            (name.startsWith('wlan') && name != 'wlan0');
        for (final addr in iface.addresses) {
          final ip = addr.address;
          if (ip.startsWith('192.168.43.') || ip.startsWith('192.168.49.')) {
            hotspotIp = ip;
          } else if (isApIface) {
            apIfaceIp ??= ip;
          } else if (name.contains('wlan')) {
            lanIp ??= ip;
          } else if (ip.startsWith('192.168.') || ip.startsWith('172.')) {
            lanIp ??= ip;
          }
        }
      }
      return hotspotIp ?? apIfaceIp ?? lanIp ?? fallback;
    } catch (_) {
      return fallback;
    }
  }

  Future<HotspotShareInfo> startServer({
    required List<QuestionBank> banks,
    required bool autoHotspot,
    void Function(int downloads)? onDownload,
  }) async {
    await stopServer();

    _bundleBytes = XxtArchiveService.exportBackupV2(
      banks: banks,
      bankSets: const [],
      wrongItems: const {},
      records: const [],
    );
    _bankCount = banks.length;
    _questionCount = banks.fold<int>(0, (sum, b) => sum + b.questions.length);
    downloadCount = 0;

    if (autoHotspot) {
      await requestSenderPermissions();
      final hs = await startNativeHotspot();
      if (hs.ok) {
        hotspotActive = true;
        lastHotspotError = '';
        activeSsid = hs.ssid;
        activePassword = hs.password;
      } else {
        hotspotActive = false;
        lastHotspotError = hs.error;
        activeSsid = '';
        activePassword = '';
      }
    } else {
      hotspotActive = false;
      activeSsid = '';
      activePassword = '';
    }

    HttpServer server;
    try {
      server = await HttpServer.bind(InternetAddress.anyIPv4, 8989, shared: true);
    } catch (_) {
      server = await HttpServer.bind(InternetAddress.anyIPv4, 0, shared: true);
    }
    _server = server;
    activePort = server.port;
    if (hotspotActive) {
      await Future<void>.delayed(const Duration(milliseconds: 450));
    }
    activeHost = await detectLocalIp(
      fallback: hotspotActive ? '192.168.43.1' : '127.0.0.1',
    );

    server.listen((HttpRequest req) async {
      try {
        final path = req.uri.path;
        if (path == '/info') {
          req.response.headers.contentType = ContentType.json;
          req.response.write(jsonEncode({
            'app': 'xiaoxintiku',
            'bankCount': _bankCount,
            'questionCount': _questionCount,
            'sizeBytes': _bundleBytes.length,
            'ssid': activeSsid,
          }));
          await req.response.close();
          return;
        }
        if (path == '/bundle.xxt') {
          req.response.headers
            ..contentType = ContentType.binary
            ..add('Content-Disposition', 'attachment; filename="xiaoxintiku_share.xxt"')
            ..contentLength = _bundleBytes.length;
          req.response.add(_bundleBytes);
          await req.response.close();
          downloadCount += 1;
          onDownload?.call(downloadCount);
          return;
        }
        // 默认返回移动端友好的网页下载页
        req.response.headers.contentType = ContentType.html;
        req.response.write(_buildLandingHtml());
        await req.response.close();
      } catch (_) {
        try {
          req.response.statusCode = HttpStatus.internalServerError;
          await req.response.close();
        } catch (e) { debugPrint('[lan_transfer_service] $e'); }
      }
    });

    final info = currentShareInfo!;
    if (hotspotActive) {
      beaconActive = await startHotspotBeacon(info.encode());
    } else {
      beaconActive = false;
    }
    return info;
  }

  String _buildLandingHtml() {
    final kb = (_bundleBytes.length / 1024).toStringAsFixed(1);
    return '''
<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>小新题库 · 局域网快传</title>
<style>
  body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;background:#f4f7fb;color:#111827;margin:0;padding:32px 20px;display:flex;justify-content:center}
  .card{background:#fff;border-radius:20px;padding:28px 24px;max-width:420px;width:100%;box-shadow:0 10px 30px rgba(15,34,61,.08);text-align:center}
  h1{font-size:20px;margin:0 0 8px;color:#0f223d}
  p{font-size:14px;color:#64748b;margin:0 0 22px;line-height:1.5}
  a.btn{display:block;background:#1e3a5f;color:#fff;text-decoration:none;font-weight:700;padding:14px 18px;border-radius:14px;font-size:15px}
</style>
</head>
<body>
  <div class="card">
    <h1>小新题库 · Wi-Fi 快传</h1>
    <p>包含 $_bankCount 个题库，共 $_questionCount 题（$kb KB）</p>
    <a class="btn" href="/bundle.xxt">下载 .xxt 题库包</a>
  </div>
</body>
</html>
''';
  }

  Future<void> stopServer() async {
    final s = _server;
    _server = null;
    if (s != null) {
      try {
        await s.close(force: true);
      } catch (e) { debugPrint('[lan_transfer_service] $e'); }
    }
    if (beaconActive) {
      await stopHotspotBeacon();
      beaconActive = false;
    }
    if (hotspotActive) {
      await stopNativeHotspot();
      hotspotActive = false;
    }
    activeHost = null;
    activePort = null;
    activeSsid = '';
    activePassword = '';
  }

  /// 直接 HTTP 下载（同一路由器 Wi-Fi 模式回退）
  static Future<Uint8List> fetchDirect(String url) async {
    final normalized = url.endsWith('/bundle.xxt')
        ? url
        : '${url.replaceAll(RegExp(r'/+$'), '')}/bundle.xxt';
    final resp = await http
        .get(Uri.parse(normalized))
        .timeout(const Duration(seconds: 25));
    if (resp.statusCode < 200 || resp.statusCode >= 300) {
      throw Exception('下载失败（HTTP ${resp.statusCode}）');
    }
    if (resp.bodyBytes.isEmpty) {
      throw Exception('对方返回了空题库包');
    }
    return resp.bodyBytes;
  }
}
