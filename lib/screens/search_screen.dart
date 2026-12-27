import 'package:flutter/material.dart';
import '../models/models.dart';
import '../services/cloze_parser.dart';
import '../state/app_state.dart';
import '../theme/app_theme.dart';
import '../widgets/mini_components.dart';
import 'quiz_screen.dart';

/// 对应小程序 pages/search/search（全局跨题库搜题）
class SearchScreen extends StatefulWidget {
  final AppState state;
  const SearchScreen({super.key, required this.state});

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  String _kw = '';

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final qText = _kw.trim().toLowerCase();

    final hits = <MapEntry<QuestionBank, Question>>[];
    if (qText.isNotEmpty) {
      for (final b in s.banks) {
        for (final q in b.questions) {
          final hay = '${q.stem} ${q.options.join(' ')} ${q.correctAnswers.join(' ')} ${q.explanation} ${b.title}'
              .toLowerCase();
          if (hay.contains(qText)) hits.add(MapEntry(b, q));
        }
      }
    }

    return Scaffold(
      backgroundColor: p.bg,
      appBar: AppBar(title: const Text('全局搜索')),
      body: Column(
        children: [
          PageHead(
            palette: p,
            tag: '搜索',
            title: '跨题库搜题',

            bottom: TextField(
              autofocus: true,
              onChanged: (v) => setState(() => _kw = v),
              style: TextStyle(color: p.textPrimary, fontSize: 14),
              decoration: InputDecoration(
                hintText: '输入关键词搜索全部题目…',
                prefixIcon: Icon(Icons.search_rounded, color: p.textMuted),
                filled: true,
                fillColor: p.bg,
                contentPadding: const EdgeInsets.symmetric(vertical: 10),
                border: OutlineInputBorder(
                  borderRadius: BorderRadius.circular(12),
                  borderSide: BorderSide(color: p.line),
                ),
              ),
            ),
          ),
          Expanded(
            child: qText.isEmpty
                ? Center(
                    child: Text('输入关键词开始检索', style: TextStyle(color: p.textMuted)),
                  )
                : hits.isEmpty
                    ? Center(
                        child: Text('没有找到匹配「$_kw」的题目',
                            style: TextStyle(color: p.textMuted)),
                      )
                    : ListView.separated(
                        padding: const EdgeInsets.all(16),
                        itemCount: hits.length,
                        separatorBuilder: (_, __) => const SizedBox(height: 10),
                        itemBuilder: (_, idx) {
                          final entry = hits[idx];
                          final b = entry.key;
                          final q = entry.value;
                          return GlassCard(
                            palette: p,
                            surfaceMode: s.settings.surfaceMode,
                            borderRadius: BorderRadius.circular(14),
                            onTap: () => Navigator.push(
                              context,
                              MaterialPageRoute(
                                builder: (_) => QuizScreen(
                                  state: s,
                                  bank: b,
                                  questions: [q],
                                  mode: StudyMode.memorize,
                                ),
                              ),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  children: [
                                    PillBadge(text: q.type.label, color: p.bar),
                                    const SizedBox(width: 6),
                                    Expanded(
                                      child: Text(
                                        b.title,
                                        maxLines: 1,
                                        overflow: TextOverflow.ellipsis,
                                        style: TextStyle(fontSize: 11.5, color: p.textMuted),
                                      ),
                                    ),
                                  ],
                                ),
                                const SizedBox(height: 6),
                                Text(
                                  ClozeParser.stripCloze(q.stem),
                                  maxLines: 3,
                                  overflow: TextOverflow.ellipsis,
                                  style: TextStyle(
                                    fontSize: 14,
                                    fontWeight: FontWeight.w600,
                                    color: p.textPrimary,
                                  ),
                                ),
                              ],
                            ),
                          );
                        },
                      ),
          ),
        ],
      ),
    );
  }
}
