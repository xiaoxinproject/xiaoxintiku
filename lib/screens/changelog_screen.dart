import 'package:flutter/material.dart';
import '../services/changelog_data.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';

/// 对应小程序 pages/changelog/changelog
class ChangelogScreen extends StatelessWidget {
  final AppState state;
  const ChangelogScreen({super.key, required this.state});

  @override
  Widget build(BuildContext context) {
    final p = state.palette;
    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('更新日志')),
      body: ListView(
        padding: const EdgeInsets.only(bottom: 36),
        children: [
          PageHead(
            palette: p,
            tag: '版本记录',
            title: '更新日志',
          ),
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              children: appChangelog.map((entry) {
                return GlassCard(
                  palette: p,
                  surfaceMode: state.settings.surfaceMode,
                  margin: const EdgeInsets.only(bottom: 12),
                  borderRadius: BorderRadius.circular(16),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          PillBadge(text: 'v${entry.version}', color: p.bar),
                          const Spacer(),
                          Text(entry.date,
                              style: TextStyle(fontSize: 12, color: p.textMuted)),
                        ],
                      ),
                      const SizedBox(height: 8),
                      Text(
                        entry.headline,
                        style: TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: p.textPrimary,
                        ),
                      ),
                      const SizedBox(height: 8),
                      ...entry.changes.map(
                        (c) => Padding(
                          padding: const EdgeInsets.only(bottom: 4),
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text('· ',
                                  style: TextStyle(
                                      color: p.bar, fontWeight: FontWeight.w800)),
                              Expanded(
                                child: Text(
                                  c,
                                  style: TextStyle(
                                    fontSize: 13,
                                    color: p.textSecondary,
                                    height: 1.45,
                                  ),
                                ),
                              ),
                            ],
                          ),
                        ),
                      ),
                    ],
                  ),
                );
              }).toList(),
            ),
          ),
        ],
      ),
    );
  }
}
