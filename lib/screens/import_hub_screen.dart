import 'package:flutter/material.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import 'bt_share_screen.dart';
import 'import_screen.dart';
import 'lan_transfer_screen.dart';
import 'subscriptions_screen.dart';

/// 合并文件导入与 JSON 导入（仅支持 .xxt 与 .json），保留蓝牙接收题库入口
class ImportHubScreen extends StatelessWidget {
  final AppState state;
  const ImportHubScreen({super.key, required this.state});

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('导入题库')),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 32),
        children: [
          PageHead(
            palette: p,
            tag: '导入中心',
            title: '选择导入方式',
          ),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 720),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  children: [
                    _entry(
                      context,
                      icon: Icons.folder_open_rounded,
                      accent: p.bar,
                      badge: '推荐',
                      title: '文件 / JSON 导入',
                      desc: '.xxt / .json',
                      onTap: () => Navigator.push(
                        context,
                        MaterialPageRoute(
                          builder: (_) => ImportScreen(state: state),
                        ),
                      ),
                    ),
                    const SizedBox(height: 12),
                    _entry(
                      context,
                      icon: Icons.bluetooth_searching_rounded,
                      accent: const Color(0xFF0EA5E9),
                      badge: '互传',
                      title: '蓝牙接收题库',
                      desc: '接收好友直传题库',
                      onTap: () => Navigator.push(
                        context,
                        MaterialPageRoute(
                          builder: (_) => BtShareScreen(
                            state: state,
                            receiveMode: true,
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(height: 12),
                    _entry(
                      context,
                      icon: Icons.wifi_tethering_rounded,
                      accent: const Color(0xFF10B981),
                      badge: '高速',
                      title: 'Wi-Fi 热点快传',
                      desc: '发送端开热点，接收端自动连接互传',
                      onTap: () => Navigator.push(
                        context,
                        MaterialPageRoute(
                          builder: (_) => LanTransferScreen(
                            state: state,
                            receiveMode: true,
                          ),
                        ),
                      ),
                    ),
                    const SizedBox(height: 12),
                    _entry(
                      context,
                      icon: Icons.rss_feed_rounded,
                      accent: const Color(0xFFF59E0B),
                      badge: '订阅',
                      title: '题库订阅与更新',
                      desc: '绑定直链 .xxt / .json 一键增量更新',
                      onTap: () => Navigator.push(
                        context,
                        MaterialPageRoute(
                          builder: (_) => SubscriptionsScreen(state: state),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  Widget _entry(
    BuildContext context, {
    required IconData icon,
    required Color accent,
    required String badge,
    required String title,
    required String desc,
    required VoidCallback onTap,
  }) {
    final p = state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    return GlassCard(
      palette: p,
      surfaceMode: state.settings.surfaceMode,
      borderRadius: BorderRadius.circular(20),
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 15),
      onTap: onTap,
      child: Row(
        children: [
          Container(
            width: 48,
            height: 48,
            decoration: BoxDecoration(
              gradient: LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [
                  accent.withValues(alpha: p.isDark ? 0.28 : 0.18),
                  accent.withValues(alpha: p.isDark ? 0.14 : 0.08),
                ],
              ),
              borderRadius: BorderRadius.circular(15),
              border: Border.all(
                color: accent.withValues(alpha: 0.22),
                width: 0.9,
              ),
            ),
            child: Icon(icon, color: accent, size: 23),
          ),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Flexible(
                      child: Text(
                        title,
                        style: TextStyle(
                          fontSize: 15.5,
                          fontWeight: FontWeight.w700,
                          color: p.textPrimary,
                        ),
                      ),
                    ),
                    const SizedBox(width: 8),
                    PillBadge(text: badge, color: accent),
                  ],
                ),
                const SizedBox(height: 4),
                Text(desc,
                    style: TextStyle(fontSize: 12.5, color: p.textMuted)),
              ],
            ),
          ),
          const SizedBox(width: 8),
          Container(
            width: 30,
            height: 30,
            decoration: BoxDecoration(
              color: softTint,
              shape: BoxShape.circle,
            ),
            alignment: Alignment.center,
            child: Icon(Icons.chevron_right_rounded, size: 19, color: p.bar),
          ),
        ],
      ),
    );
  }
}
