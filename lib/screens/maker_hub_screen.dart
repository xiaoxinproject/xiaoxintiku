import 'package:flutter/material.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import 'ai_source_hub_screen.dart';
import 'maker_screen.dart';

/// 对应小程序 pages/maker-hub/maker-hub（统一二级卡片风格，合并批量文本制题与手工录题）
class MakerHubScreen extends StatelessWidget {
  final AppState state;
  const MakerHubScreen({super.key, required this.state});

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('自己出题')),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 32),
        children: [
          PageHead(
            palette: p,
            tag: '制题中心',
            title: '选择制题方式',
          ),
          Center(
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 720),
              child: Padding(
                padding: const EdgeInsets.all(16),
                child: Column(
                  children: [
                    _card(
                      context,
                      icon: Icons.auto_awesome_rounded,
                      accent: p.bar,
                      badge: 'AI',
                      title: 'AI 智能生成题库',
                      desc: '',
                      onTap: () => Navigator.push(
                        context,
                        MaterialPageRoute(
                          builder: (_) => AiSourceHubScreen(state: state),
                        ),
                      ),
                    ),
                    const SizedBox(height: 12),
                    _card(
                      context,
                      icon: Icons.edit_note_rounded,
                      accent: const Color(0xFF10B981),
                      badge: '高效',
                      title: '手工与批量录题',
                      desc: '',
                      onTap: () => Navigator.push(
                        context,
                        MaterialPageRoute(
                          builder: (_) => MakerScreen(state: state),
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

  Widget _card(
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
                if (desc.isNotEmpty) ...[
                  const SizedBox(height: 4),
                  Text(desc,
                      style: TextStyle(fontSize: 12.5, color: p.textMuted)),
                ],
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
