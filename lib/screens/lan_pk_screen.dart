import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:http/http.dart' as http;
import '../models/models.dart';
import '../services/lan_transfer_service.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';

/// 局域网实时 PK / 同步带背页面（复用热点 / Wi-Fi 直连，无需公网服务器）
class LanPkScreen extends StatefulWidget {
  final AppState state;
  final QuestionBank? bank;

  const LanPkScreen({
    super.key,
    required this.state,
    this.bank,
  });

  @override
  State<LanPkScreen> createState() => _LanPkScreenState();
}

class _LanPkScreenState extends State<LanPkScreen> {
  bool _isHost = true;
  HttpServer? _server;
  String? _roomUrl;
  int _qIndex = 0;
  int _hostScore = 0;
  int _guestScore = 0;
  String _status = '';
  bool _answeredCurrent = false;

  // Guest state
  final TextEditingController _urlCtrl = TextEditingController();
  Timer? _pollTimer;
  Map<String, dynamic>? _remoteState;
  int _lastRemoteIndex = -1;

  AppState get state => widget.state;
  QuestionBank? get _activeBank =>
      widget.bank ?? (state.banks.isNotEmpty ? state.banks.first : null);

  @override
  void dispose() {
    _pollTimer?.cancel();
    _server?.close(force: true);
    _urlCtrl.dispose();
    super.dispose();
  }

  Future<void> _startHostRoom() async {
    final bank = _activeBank;
    if (bank == null || bank.questions.isEmpty) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请先准备至少一个非空题库')),
      );
      return;
    }
    await _server?.close(force: true);
    final srv = await HttpServer.bind(InternetAddress.anyIPv4, 8990, shared: true);
    _server = srv;
    final ip = await LanTransferService.detectLocalIp();
    srv.listen((req) async {
      try {
        if (req.uri.path == '/pk/state') {
          final q = bank.questions[_qIndex.clamp(0, bank.questions.length - 1)];
          req.response.headers.contentType = ContentType.json;
          req.response.write(jsonEncode({
            'bankTitle': bank.title,
            'index': _qIndex,
            'total': bank.questions.length,
            'hostScore': _hostScore,
            'guestScore': _guestScore,
            'stem': q.stem,
            'options': q.options,
            'answerIndices': q.answerIndices,
          }));
          await req.response.close();
          return;
        }
        if (req.uri.path == '/pk/score' && req.method == 'POST') {
          final body = await utf8.decoder.bind(req).join();
          final data = jsonDecode(body) as Map<String, dynamic>;
          if (data['correct'] == true && mounted) {
            setState(() => _guestScore++);
          }
          req.response.headers.contentType = ContentType.json;
          req.response.write(jsonEncode({'ok': true, 'guestScore': _guestScore}));
          await req.response.close();
          return;
        }
        req.response.statusCode = HttpStatus.notFound;
        await req.response.close();
      } catch (_) {
        try {
          req.response.statusCode = HttpStatus.internalServerError;
          await req.response.close();
        } catch (e) { debugPrint('[lan_pk_screen] $e'); }
      }
    });
    if (!mounted) return;
    setState(() {
      _roomUrl = 'http://$ip:${srv.port}';
      _qIndex = 0;
      _hostScore = 0;
      _guestScore = 0;
      _answeredCurrent = false;
      _status = '房间已创建，把下方地址发给对手即可同步开练';
    });
  }

  void _joinGuestRoom() {
    final raw = _urlCtrl.text.trim().replaceAll(RegExp(r'/+$'), '');
    if (raw.isEmpty || !raw.startsWith('http')) {
      ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
        const SnackBar(content: Text('请输入主机显示的 http:// 地址')),
      );
      return;
    }
    _pollTimer?.cancel();
    setState(() => _status = '正在同步房间状态…');
    _pollTimer = Timer.periodic(const Duration(milliseconds: 1200), (_) async {
      try {
        final resp = await http
            .get(Uri.parse('$raw/pk/state'))
            .timeout(const Duration(seconds: 3));
        if (resp.statusCode == 200 && mounted) {
          final data = jsonDecode(resp.body) as Map<String, dynamic>;
          final newIdx = (data['index'] as num?)?.toInt() ?? 0;
          setState(() {
            _remoteState = data;
            _hostScore = (data['hostScore'] as num?)?.toInt() ?? 0;
            _guestScore = (data['guestScore'] as num?)?.toInt() ?? 0;
            if (newIdx != _lastRemoteIndex) {
              _lastRemoteIndex = newIdx;
              _answeredCurrent = false;
            }
            _status = '已同步：${data['bankTitle'] ?? ''}';
          });
        }
      } catch (_) {
        if (mounted) setState(() => _status = '等待主机响应…');
      }
    });
  }

  Future<void> _submitGuestAnswer(int optIdx) async {
    if (_answeredCurrent || _remoteState == null) return;
    final raw = _urlCtrl.text.trim().replaceAll(RegExp(r'/+$'), '');
    final ans = (_remoteState!['answerIndices'] as List<dynamic>? ?? const [])
        .map((e) => (e as num).toInt())
        .toList();
    final ok = ans.contains(optIdx);
    setState(() => _answeredCurrent = true);
    try {
      await http.post(
        Uri.parse('$raw/pk/score'),
        headers: const {'Content-Type': 'application/json'},
        body: jsonEncode({'correct': ok}),
      );
    } catch (e) { debugPrint('[lan_pk_screen] $e'); }
  }

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    final bank = _activeBank;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('局域网实时 PK')),
      body: EdgeFadeOverlay(
        bgColor: p.bg,
        child: SafeArea(
        top: false,
        child: ListView(
        padding: const EdgeInsets.only(bottom: 48),
        children: [
          PageHead(
            palette: p,
            tag: '双人对战',
            title: '局域网实时 PK',
          ),
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 0),
            child: Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 720),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  SegmentedButton<bool>(
                    segments: const [
                      ButtonSegment(value: true, label: Text('我是房主（带背）')),
                      ButtonSegment(value: false, label: Text('加入房间（PK）')),
                    ],
                    selected: {_isHost},
                    onSelectionChanged: (s) {
                      _pollTimer?.cancel();
                      setState(() {
                        _isHost = s.first;
                        _status = '';
                      });
                    },
                  ),
                  const SizedBox(height: 14),
                  GlassCard(
                    palette: p,
                    surfaceMode: state.settings.surfaceMode,
                    borderRadius: BorderRadius.circular(18),
                    padding: const EdgeInsets.all(14),
                    child: Semantics(
                      label: '当前比分，房主 $_hostScore 分，对手 $_guestScore 分',
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.spaceAround,
                        children: [
                          Text('房主得分：$_hostScore',
                              style: TextStyle(
                                  fontSize: 15,
                                  fontWeight: FontWeight.w800,
                                  fontFeatures: const [FontFeature.tabularFigures()],
                                  color: p.bar)),
                          Text('对手得分：$_guestScore',
                              style: TextStyle(
                                  fontSize: 15,
                                  fontWeight: FontWeight.w800,
                                  fontFeatures: const [FontFeature.tabularFigures()],
                                  color: p.success)),
                        ],
                      ),
                    ),
                  ),
                  const SizedBox(height: 14),
                  if (_isHost) _buildHostCard(p, bank) else _buildGuestCard(p),
                  if (_status.isNotEmpty) ...[
                    const SizedBox(height: 10),
                    Text(_status,
                        textAlign: TextAlign.center,
                        style: TextStyle(fontSize: 12.5, color: p.textMuted)),
                  ],
                ],
              ),
            ),
          ),
          ),
        ],
      ),
      ),
      ),
    );
  }

  Widget _buildHostCard(AppPalette p, QuestionBank? bank) {
    final running = _roomUrl != null && bank != null && bank.questions.isNotEmpty;
    return GlassCard(
      palette: p,
      surfaceMode: state.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      padding: const EdgeInsets.all(16),
      child: running
          ? Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: PillBadge(text: '房号 $_roomUrl', color: p.bar),
                      ),
                    ),
                    IconButton(
                      tooltip: '复制房间地址',
                      onPressed: () {
                        Clipboard.setData(ClipboardData(text: _roomUrl!));
                        ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                          const SnackBar(content: Text('已复制房间地址')),
                        );
                      },
                      icon: const Icon(Icons.copy_rounded, size: 18),
                    ),
                  ],
                ),
                const SizedBox(height: 10),
                Text(
                  '第 ${_qIndex + 1}/${bank.questions.length} 题：${bank.questions[_qIndex].stem}',
                  style: TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.w700,
                    color: p.textPrimary,
                  ),
                ),
                const SizedBox(height: 10),
                ...List.generate(bank.questions[_qIndex].options.length, (i) {
                  return Padding(
                    padding: const EdgeInsets.only(bottom: 8),
                    child: OutlinedButton(
                      onPressed: _answeredCurrent
                          ? null
                          : () {
                              final ok = bank.questions[_qIndex].answerIndices
                                  .contains(i);
                              setState(() {
                                _answeredCurrent = true;
                                if (ok) _hostScore++;
                              });
                            },
                      child: Align(
                        alignment: Alignment.centerLeft,
                        child: Text(
                          '${String.fromCharCode(65 + i)}. ${bank.questions[_qIndex].options[i]}',
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                    ),
                  );
                }),
                const SizedBox(height: 8),
                Row(
                  children: [
                    Expanded(
                      child: OutlinedButton(
                        onPressed: _qIndex > 0
                            ? () => setState(() {
                                  _qIndex--;
                                  _answeredCurrent = false;
                                })
                            : null,
                        child: const Text('上一题', maxLines: 1, overflow: TextOverflow.ellipsis),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: FilledButton(
                        onPressed: _qIndex < bank.questions.length - 1
                            ? () => setState(() {
                                  _qIndex++;
                                  _answeredCurrent = false;
                                })
                            : null,
                        child: const Text('切到下一题'),
                      ),
                    ),
                  ],
                ),
              ],
            )
          : FilledButton.icon(
              onPressed: _startHostRoom,
              icon: const Icon(Icons.sports_esports_rounded),
              label: const Text('开启局域网 PK 房间'),
            ),
    );
  }

  Widget _buildGuestCard(AppPalette p) {
    final opts = (_remoteState?['options'] as List<dynamic>? ?? const [])
        .map((e) => e.toString())
        .toList();
    return GlassCard(
      palette: p,
      surfaceMode: state.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _urlCtrl,
                  decoration: InputDecoration(
                    hintText: 'http://192.168.x.x:8990',
                    filled: true,
                    fillColor: p.bg,
                    border: OutlineInputBorder(
                      borderRadius: BorderRadius.circular(14),
                      borderSide: BorderSide.none,
                    ),
                  ),
                ),
              ),
              const SizedBox(width: 8),
              FilledButton(
                onPressed: _joinGuestRoom,
                child: const Text('加入'),
              ),
            ],
          ),
          if (_remoteState != null) ...[
            const SizedBox(height: 14),
            Text(
              '第 ${(_remoteState!['index'] as num).toInt() + 1}/${_remoteState!['total']} 题：${_remoteState!['stem']}',
              style: TextStyle(
                fontSize: 15,
                fontWeight: FontWeight.w700,
                color: p.textPrimary,
              ),
            ),
            const SizedBox(height: 10),
            ...List.generate(opts.length, (i) {
              return Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: OutlinedButton(
                  onPressed:
                      _answeredCurrent ? null : () => _submitGuestAnswer(i),
                  child: Align(
                    alignment: Alignment.centerLeft,
                    child: Text(
                      '${String.fromCharCode(65 + i)}. ${opts[i]}',
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ),
                ),
              );
            }),
          ],
        ],
      ),
    );
  }
}
