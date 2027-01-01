import 'dart:convert';
import 'dart:async';
import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../models/models.dart';
import '../services/cloze_parser.dart';
import '../services/hesitation_service.dart';
import '../services/llm_client.dart';
import '../services/variant_service.dart';
import '../state/app_state.dart';
import '../services/keyboard_hint_service.dart';
import '../theme/app_theme.dart';
import '../utils/adaptive_layout.dart';
import '../widgets/cloze_text.dart';
import '../widgets/markdown_math_view.dart';
import '../widgets/mini_components.dart';
import '../widgets/question_images.dart';
import '../widgets/scratchpad_overlay.dart';
import 'llm_settings_screen.dart';
import 'result_screen.dart';

class _ShuffledOption {
  final int origIndex;
  final String text;
  const _ShuffledOption(this.origIndex, this.text);
}

/// 1:1 复刻小程序 pages/quiz/quiz（含 8369 做题、8377 背题、8371/8372 闪卡、8374 AI 解析助手底部面板）
class QuizScreen extends StatefulWidget {
  final AppState state;
  final QuestionBank bank;
  final List<Question> questions;
  final StudyMode mode;

  const QuizScreen({
    super.key,
    required this.state,
    required this.bank,
    required this.questions,
    required this.mode,
  });

  @override
  State<QuizScreen> createState() => _QuizScreenState();
}

class _QuizScreenState extends State<QuizScreen> {
  late List<Question> _queue;
  final Map<String, int> _requeueCounts = {};
  final Map<String, List<_ShuffledOption>> _shuffledCache = {};
  final Map<String, List<ScratchStroke>> _strokeMemory = {};
  final List<Question> _wrongQuestions = [];
  final Set<String> _viewedIds = {};
  final Map<int, bool> _answeredResultByIndex = {};

  int _index = 0;
  int _correctTotal = 0;
  int _answeredTotal = 0;
  final Set<int> _selectedOrigIndices = {};
  final TextEditingController _inputCtrl = TextEditingController();
  bool _submitted = false;
  int _questionShownAtMs = DateTime.now().millisecondsSinceEpoch;
  int _optionChangeCount = 0;
  HesitationRecord? _lastHesitation;
  bool _generatingVariants = false;
  bool _lastCorrect = false;
  bool _flipped = false;
  int _flashcardSlideDir = 1;
  bool _memorizeMaskEnabled = true;
  bool _memorizeRevealed = false;
  bool _paused = false;
  bool _showScratchpad = false;
  bool _revealAllCloze = false;
  late DateTime _startedAt;
  Timer? _timer;
  final ValueNotifier<int> _elapsedSec = ValueNotifier<int>(0);
  final FocusNode _kbFocus = FocusNode();

  @override
  void initState() {
    super.initState();
    _startedAt = DateTime.now();
    _queue = [...widget.questions];

    final prio = widget.state.settings.priorityOrder;
    if (prio == 'wrong') {
      _queue.sort((a, b) {
        final aw =
            widget.state.wrongItems['${widget.bank.id}::${a.id}'] != null
                ? 0
                : 1;
        final bw =
            widget.state.wrongItems['${widget.bank.id}::${b.id}'] != null
                ? 0
                : 1;
        return aw.compareTo(bw);
      });
    } else if (prio == 'starred') {
      _queue.sort(
          (a, b) => (b.flags.favorite ? 1 : 0).compareTo(a.flags.favorite ? 1 : 0));
    }
    if (widget.mode == StudyMode.random) _queue.shuffle();
    if (_queue.isNotEmpty) _viewedIds.add(_queue.first.id);

    if (widget.mode != StudyMode.flashcard) {
      _timer = Timer.periodic(const Duration(seconds: 1), (_) {
        if (mounted && !_paused) _elapsedSec.value++;
      });
    }
  }

  @override
  void dispose() {
    _timer?.cancel();
    _elapsedSec.dispose();
    _kbFocus.dispose();
    _inputCtrl.dispose();
    super.dispose();
  }

  Question get _current => _queue[_index];

  String _formatElapsed(int sec) {
    final m = (sec ~/ 60).toString().padLeft(2, '0');
    final s = (sec % 60).toString().padLeft(2, '0');
    return '$m:$s';
  }

  List<_ShuffledOption> _optionsFor(Question q) {
    return _shuffledCache.putIfAbsent(q.id, () {
      final list = List.generate(
          q.options.length, (i) => _ShuffledOption(i, q.options[i]));
      if (widget.state.settings.shuffleOptions &&
          widget.mode != StudyMode.memorize) {
        list.shuffle();
      }
      return list;
    });
  }

  Future<void> _toggleFavorite(Question q) async {
    final nextFav = !q.flags.favorite;
    final updated = q.copyWith(flags: q.flags.copyWith(favorite: nextFav));
    setState(() {
      _queue[_index] = updated;
    });
    await widget.state.toggleQuestionFlag(
      widget.bank.id,
      q.id,
      favorite: nextFav,
    );
  }

  String _answerText(Question q) {
    if (q.answerIndices.isNotEmpty && q.options.isNotEmpty) {
      return q.answerIndices
          .map((i) => i < q.options.length
              ? '${String.fromCharCode(65 + i)}. ${q.options[i]}'
              : '')
          .where((s) => s.isNotEmpty)
          .join('\n');
    }
    return q.correctAnswers.join(' / ');
  }

  @override
  Widget build(BuildContext context) {
    final s = widget.state;
    final p = s.palette;
    final q = _current;
    final isFlashcard = widget.mode == StudyMode.flashcard;
    final isMemorize = widget.mode == StudyMode.memorize;

    return KeyboardListener(
      focusNode: _kbFocus,
      autofocus: true,
      onKeyEvent: _handleKeyEvent,
      child: Scaffold(
        backgroundColor: p.bg,
        body: SafeArea(
          child: Stack(
            children: [
              Column(
                children: [
                  if (isFlashcard)
                    _buildFlashcardHeader(p)
                  else
                    _buildQuizHeader(p, isMemorize),
                  if (!isFlashcard) ...[
                    ClipRRect(
                      borderRadius: BorderRadius.circular(4),
                      child: LinearProgressIndicator(
                      value: (_index + 1) / _queue.length,
                      minHeight: 4.5,
                      color: p.bar,
                      backgroundColor: p.line.withValues(alpha: 0.4),
                    ),
                    ),
                    _buildMetaRow(p, isMemorize),
                  ],
                  Expanded(
                    child: AdaptiveCenter(
                      maxWidth: AdaptiveLayout.of(context).quizMaxWidth,
                      child: isFlashcard
                          ? _buildFlashcardView(q, p, s)
                          : _buildNormalQuizView(q, p, s, isMemorize),
                    ),
                  ),
                  if (isFlashcard)
                    _buildFlashcardBottomBar(q, p)
                  else
                    _buildQuizBottomBar(q, p, isMemorize),
                ],
              ),
              if (_showScratchpad)
                ScratchpadOverlay(
                  palette: p,
                  surfaceMode: s.settings.surfaceMode,
                  onClose: () => setState(() => _showScratchpad = false),
                ),
              if (_paused && !isFlashcard)
                Positioned.fill(
                  child: Container(
                    color: Colors.black.withValues(alpha: 0.45),
                    alignment: Alignment.center,
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 32, vertical: 24),
                      decoration: BoxDecoration(
                        color: glassSurfaceColor(p, s.settings.surfaceMode),
                        borderRadius: BorderRadius.circular(22),
                      ),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            '已暂停计时',
                            style: TextStyle(
                              fontSize: 18,
                              fontWeight: FontWeight.w700,
                              color: p.textPrimary,
                            ),
                          ),
                          const SizedBox(height: 16),
                          GestureDetector(
                            onTap: () => setState(() => _paused = false),
                            child: Container(
                              padding: const EdgeInsets.symmetric(
                                  horizontal: 28, vertical: 11),
                              decoration: BoxDecoration(
                                color: p.bar,
                                borderRadius: BorderRadius.circular(999),
                              ),
                              child: const Text(
                                '继续练习',
                                style: TextStyle(
                                  color: Colors.white,
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              if (_showScratchpad)
                ScratchpadOverlay(
                  strokes: _strokeMemory.putIfAbsent(q.id, () => []),
                  palette: p,
                  onChanged: () {},
                  onClose: () => setState(() => _showScratchpad = false),
                ),
            ],
          ),
        ),
      ),
    );
  }

  /// 8369 / 8377 顶部栏：< 题库名 · 背题   03:18  [暂停]
  Widget _buildQuizHeader(AppPalette p, bool isMemorize) {
    final pillTint = Color.alphaBlend(p.bar.withValues(alpha: 0.12), p.card);
    final title = isMemorize ? '${widget.bank.title} · 背题' : widget.bank.title;

    return Container(
      height: 52,
      padding: const EdgeInsets.symmetric(horizontal: 10),
      color: glassSurfaceColor(p, widget.state.settings.surfaceMode),
      child: Row(
        children: [
          IconButton(
            icon: const Icon(Icons.chevron_left_rounded, size: 28),
            color: p.bar,
            visualDensity: VisualDensity.compact,
            onPressed: () => Navigator.maybePop(context),
          ),
          Expanded(
            child: Text(
              title,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                fontSize: 15.5,
                fontWeight: FontWeight.w600,
                color: p.textSecondary,
              ),
            ),
          ),
          ValueListenableBuilder<int>(
            valueListenable: _elapsedSec,
            builder: (_, sec, __) => Text(
              _formatElapsed(sec),
              style: TextStyle(
                fontSize: 14,
                fontWeight: FontWeight.w600,
                color: p.textMuted,
                fontFeatures: const [FontFeature.tabularFigures()],
              ),
            ),
          ),
          const SizedBox(width: 6),
          Semantics(
            label: '手写草稿板',
            child: IconButton(
              tooltip: '草稿板',
              visualDensity: VisualDensity.compact,
              iconSize: 20,
              color: _showScratchpad ? p.bar : p.textMuted,
              icon: const Icon(Icons.draw_rounded),
              onPressed: () {
                HapticFeedback.selectionClick();
                setState(() => _showScratchpad = !_showScratchpad);
              },
            ),
          ),
          const SizedBox(width: 4),
          GestureDetector(
            onTap: () => setState(() => _paused = !_paused),
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
              decoration: BoxDecoration(
                color: pillTint,
                borderRadius: BorderRadius.circular(999),
              ),
              child: Text(
                _paused ? '继续' : '暂停',
                style: TextStyle(
                  fontSize: 12.5,
                  fontWeight: FontWeight.w600,
                  color: p.bar,
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }

  /// 8371 / 8372 闪卡顶部栏：< 题库名 · 闪卡   [✦ AI 解析]  [▦ 1/50]
  Widget _buildFlashcardHeader(AppPalette p) {
    final pillTint = Color.alphaBlend(p.bar.withValues(alpha: 0.12), p.card);
    return Container(
      height: 54,
      padding: const EdgeInsets.symmetric(horizontal: 10),
      color: Colors.transparent,
      child: Row(
        children: [
          IconButton(
            icon: const Icon(Icons.chevron_left_rounded, size: 28),
            color: p.textPrimary,
            visualDensity: VisualDensity.compact,
            onPressed: () => Navigator.maybePop(context),
          ),
          Expanded(
            child: Text(
              '${widget.bank.title} · 闪卡',
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                fontSize: 15.5,
                fontWeight: FontWeight.w700,
                color: p.textPrimary,
              ),
            ),
          ),
          _headerPillButton(
            label: 'AI 助手',
            icon: Icons.auto_awesome_rounded,
            bg: pillTint,
            fg: p.bar,
            keyHint: 'M',
            onTap: _openAiTutorSheet,
          ),
          const SizedBox(width: 8),
          _headerPillButton(
            label: '${_index + 1}/${_queue.length}',
            icon: Icons.grid_view_rounded,
            bg: p.card,
            fg: p.textPrimary,
            borderColor: p.line,
            onTap: _openAnswerSheet,
          ),
        ],
      ),
    );
  }

  /// 8369 / 8377 进度与操作行：5 / 50  [已看 7]     [✦ AI 解析]  [▦ 答题卡]
  Widget _buildMetaRow(AppPalette p, bool isMemorize) {
    final pillTint = Color.alphaBlend(p.bar.withValues(alpha: 0.12), p.card);
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 12, 16, 6),
      child: Column(
        children: [
          Row(
            children: [
              RichText(
                text: TextSpan(
                  children: [
                    TextSpan(
                      text: '${_index + 1}',
                      style: TextStyle(
                        fontSize: 21,
                        fontWeight: FontWeight.w800,
                        color: p.textPrimary,
                      ),
                    ),
                    TextSpan(
                      text: ' / ${_queue.length}',
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w500,
                        color: p.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              if (isMemorize) ...[
                const SizedBox(width: 10),
                Container(
                  padding:
                      const EdgeInsets.symmetric(horizontal: 10, vertical: 3),
                  decoration: BoxDecoration(
                    color: p.line.withValues(alpha: 0.45),
                    borderRadius: BorderRadius.circular(999),
                  ),
                  child: Text(
                    '已看 ${_viewedIds.length}',
                    style: TextStyle(
                      fontSize: 11.5,
                      fontWeight: FontWeight.w600,
                      color: p.textSecondary,
                    ),
                  ),
                ),
              ],
              const Spacer(),
              _headerPillButton(
                label: 'AI 解析',
                icon: Icons.auto_awesome_rounded,
                bg: pillTint,
                fg: p.bar,
                keyHint: 'M',
                onTap: _openAiTutorSheet,
              ),
              const SizedBox(width: 8),
              _headerPillButton(
                label: '答题卡',
                icon: Icons.grid_view_rounded,
                bg: p.card,
                fg: p.textPrimary,
                borderColor: p.line,
                keyHint: 'G',
                onTap: _openAnswerSheet,
              ),
            ],
          ),
          if (isMemorize) ...[
            const SizedBox(height: 10),
            Row(
              mainAxisAlignment: MainAxisAlignment.end,
              children: [
                GestureDetector(
                  onTap: () => setState(() {
                    _memorizeMaskEnabled = !_memorizeMaskEnabled;
                    _memorizeRevealed = !_memorizeMaskEnabled;
                  }),
                  child: Container(
                    padding:
                        const EdgeInsets.symmetric(horizontal: 14, vertical: 6),
                    decoration: BoxDecoration(
                      color: _memorizeMaskEnabled ? p.bar : pillTint,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Icon(
                          _memorizeMaskEnabled
                              ? Icons.visibility_off_outlined
                              : Icons.visibility_outlined,
                          size: 14,
                          color: _memorizeMaskEnabled ? onBarColor(p) : p.bar,
                        ),
                        const SizedBox(width: 5),
                        Text(
                          _memorizeMaskEnabled ? '关闭遮罩（显示答案）' : '开启遮罩（隐藏答案）',
                          style: TextStyle(
                            fontSize: 12,
                            fontWeight: FontWeight.w600,
                            color: _memorizeMaskEnabled ? onBarColor(p) : p.bar,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }

  Widget _headerPillButton({
    required String label,
    required IconData icon,
    required Color bg,
    required Color fg,
    Color? borderColor,
    String? keyHint,
    required VoidCallback onTap,
  }) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 6),
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(999),
          border: borderColor != null ? Border.all(color: borderColor) : null,
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Icon(icon, size: 14, color: fg),
            const SizedBox(width: 4),
            Text(
              label,
              style: TextStyle(
                fontSize: 12.5,
                fontWeight: FontWeight.w700,
                color: fg,
                height: 1.15,
              ),
            ),
            if (keyHint != null)
              KeyHintBadge(
                label: keyHint,
                palette: widget.state.palette,
                margin: const EdgeInsets.only(left: 5),
                fontSize: 11.0,
              ),
          ],
        ),
      ),
    );
  }

  Widget _buildFavoritePill(Question q, AppPalette p) {
    final fav = q.flags.favorite;
    return GestureDetector(
      onTap: () => _toggleFavorite(q),
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
        decoration: BoxDecoration(
          color: fav
              ? p.warning.withValues(alpha: p.isDark ? 0.24 : 0.16)
              : p.line.withValues(alpha: 0.35),
          borderRadius: BorderRadius.circular(999),
          border: Border.all(
            color: fav
                ? p.warning.withValues(alpha: p.isDark ? 0.45 : 0.38)
                : Colors.transparent,
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(
              fav ? Icons.star_rounded : Icons.star_outline_rounded,
              size: 14,
              color: fav ? p.warning : p.textMuted,
            ),
            const SizedBox(width: 3),
            Text(
              fav ? '已收藏' : '收藏',
              style: TextStyle(
                fontSize: 11.5,
                fontWeight: FontWeight.w600,
                color: fav ? p.warning : p.textMuted,
              ),
            ),
          ],
        ),
      ),
    );
  }

  /// 8371 / 8372 闪卡正面 & 背面
  Widget _buildFlashcardView(Question q, AppPalette p, AppState s) {
    final backAnswer = _answerText(q);
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    final pillTint = Color.alphaBlend(p.bar.withValues(alpha: 0.12), p.card);

    return Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 760),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
          child: GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: () => setState(() => _flipped = !_flipped),
            onHorizontalDragEnd: (details) {
              final vx = details.primaryVelocity ?? 0;
              if (vx < -220 && _index < _queue.length - 1) {
                setState(() {
                  _flashcardSlideDir = 1;
                  _flashcardSlideDir = 1;
      _index++;
                  _flipped = false;
                  _resetPerQuestion();
                });
              } else if (vx > 220 && _index > 0) {
                setState(() {
                  _flashcardSlideDir = -1;
                  _flashcardSlideDir = -1;
        _index--;
                  _flipped = false;
                  _resetPerQuestion();
                });
              }
            },
            child: AnimatedSwitcher(
              duration: const Duration(milliseconds: 260),
              switchInCurve: Curves.easeOutCubic,
              switchOutCurve: Curves.easeInCubic,
              transitionBuilder: (child, anim) {
                final isIncoming = child.key == ValueKey('fc_${q.id}_$_index');
                final offsetBegin = isIncoming
                    ? Offset(_flashcardSlideDir * 0.28, 0)
                    : Offset(-_flashcardSlideDir * 0.22, 0);
                return FadeTransition(
                  opacity: anim,
                  child: SlideTransition(
                    position: Tween<Offset>(
                      begin: offsetBegin,
                      end: Offset.zero,
                    ).animate(anim),
                    child: child,
                  ),
                );
              },
              child: KeyedSubtree(
                key: ValueKey('fc_${q.id}_$_index'),
                child: TweenAnimationBuilder<double>(
                  tween: Tween(begin: 0, end: _flipped ? math.pi : 0),
              duration: const Duration(milliseconds: 360),
              curve: Curves.easeOutCubic,
              builder: (ctx, angle, _) {
                final isBack = angle > math.pi / 2;
                return Transform(
                  alignment: Alignment.center,
                  transform: Matrix4.identity()
                    ..setEntry(3, 2, 0.001)
                    ..rotateY(angle),
                  child: Transform(
                    alignment: Alignment.center,
                    transform: Matrix4.rotationY(isBack ? math.pi : 0),
                    child: Container(
                      width: double.infinity,
                      height: double.infinity,
                      padding: const EdgeInsets.all(22),
                      decoration: BoxDecoration(
                        color: glassSurfaceColor(p, s.settings.surfaceMode),
                        borderRadius: BorderRadius.circular(24),
                        boxShadow: [
                          BoxShadow(
                            color: Colors.black.withValues(alpha: 0.05),
                            blurRadius: 16,
                            offset: const Offset(0, 6),
                          ),
                        ],
                      ),
                      child: SingleChildScrollView(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            if (!isBack) ...[
                              Container(
                                padding: const EdgeInsets.symmetric(
                                    horizontal: 10, vertical: 4),
                                decoration: BoxDecoration(
                                  color: pillTint,
                                  borderRadius: BorderRadius.circular(999),
                                ),
                                child: Text(
                                  q.type.label,
                                  style: TextStyle(
                                    fontSize: 12,
                                    fontWeight: FontWeight.w700,
                                    color: p.bar,
                                  ),
                                ),
                              ),
                              const SizedBox(height: 18),
                              ClozeText(
                                text: q.stem,
                                palette: p,
                                fontSize: 19,
                                revealAll: _revealAllCloze,
                                bold: true,
                              surfaceMode: s.settings.surfaceMode,),
                              if (q.images.isNotEmpty)
                                QuestionImageGallery(
                                  images: q.images,
                                  palette: p,
                                  maxHeight: 190,
                                ),
                            ] else ...[
                              Container(
                                padding: const EdgeInsets.symmetric(
                                    horizontal: 12, vertical: 5),
                                decoration: BoxDecoration(
                                  color: p.success.withValues(
                                      alpha: p.isDark ? 0.22 : 0.14),
                                  borderRadius: BorderRadius.circular(999),
                                ),
                                child: Text(
                                  '答案与解析',
                                  style: TextStyle(
                                    fontSize: 12.5,
                                    fontWeight: FontWeight.w700,
                                    color: p.success,
                                  ),
                                ),
                              ),
                              const SizedBox(height: 14),
                              // 绿色 tinted 正确答案框（深浅色自适应）
                              Container(
                                width: double.infinity,
                                padding: const EdgeInsets.all(16),
                                decoration: BoxDecoration(
                                  color: p.success.withValues(
                                      alpha: p.isDark ? 0.14 : 0.08),
                                  borderRadius: BorderRadius.circular(16),
                                  border: Border.all(
                                    color: p.success.withValues(
                                        alpha: p.isDark ? 0.36 : 0.28),
                                  ),
                                ),
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Text(
                                      '正确答案',
                                      style: TextStyle(
                                        fontSize: 12.5,
                                        fontWeight: FontWeight.w700,
                                        color: p.success,
                                      ),
                                    ),
                                    const SizedBox(height: 6),
                                    Text(
                                      backAnswer.isEmpty ? '（暂无标准答案）' : backAnswer,
                                      style: TextStyle(
                                        fontSize: 18,
                                        fontWeight: FontWeight.w800,
                                        color: p.textPrimary,
                                      ),
                                    ),
                                  ],
                                ),
                              ),
                              if (q.explanation.isNotEmpty) ...[
                                const SizedBox(height: 12),
                                Container(
                                  width: double.infinity,
                                  padding: const EdgeInsets.all(16),
                                  decoration: BoxDecoration(
                                    color: softTint,
                                    borderRadius: BorderRadius.circular(16),
                                  ),
                                  child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Text(
                                        '解析',
                                        style: TextStyle(
                                          fontSize: 12.5,
                                          fontWeight: FontWeight.w700,
                                          color: p.textMuted,
                                        ),
                                      ),
                                      const SizedBox(height: 6),
                                      ClozeText(
                                        text: q.explanation,
                                        palette: p,
                                        fontSize: 14.5,
                                        revealAll: true,
                                        surfaceMode: s.settings.surfaceMode,
                                      ),
                                    ],
                                  ),
                                ),
                              ],
                              const SizedBox(height: 12),
                              // 可编辑个人笔记框
                              GestureDetector(
                                onTap: () => _editNoteDialog(q),
                                child: Container(
                                  width: double.infinity,
                                  padding: const EdgeInsets.all(16),
                                  decoration: BoxDecoration(
                                    color: softTint,
                                    borderRadius: BorderRadius.circular(16),
                                  ),
                                  child: Column(
                                    crossAxisAlignment:
                                        CrossAxisAlignment.start,
                                    children: [
                                      Row(
                                        mainAxisSize: MainAxisSize.min,
                                        crossAxisAlignment: CrossAxisAlignment.center,
                                        children: [
                                          _PenVectorIcon(size: 13, color: p.textMuted),
                                          const SizedBox(width: 5),
                                          Text(
                                            '个人笔记',
                                            style: TextStyle(
                                              fontSize: 12.5,
                                              fontWeight: FontWeight.w700,
                                              color: p.textMuted,
                                            ),
                                          ),
                                        ],
                                      ),
                                      const SizedBox(height: 6),
                                      Text(
                                        q.note.trim().isEmpty
                                            ? '暂无笔记，点此添加'
                                            : q.note,
                                        style: TextStyle(
                                          fontSize: 14,
                                          color: q.note.trim().isEmpty
                                              ? p.textSecondary
                                              : p.textPrimary,
                                        ),
                                      ),
                                    ],
                                  ),
                                ),
                              ),
                              const SizedBox(height: 18),
                              // 8372.jpg 三按钮：没记住 / 模糊 / 认识
                              Row(
                                children: [
                                  _fsrsPillBtn(
                                    '没记住',
                                    const Color(0xFFEF4444),
                                    () => _rateFlashcard(1),
                                    keyHint: '1',
                                  ),
                                  const SizedBox(width: 10),
                                  _fsrsPillBtn(
                                    '模糊',
                                    const Color(0xFFF59E0B),
                                    () => _rateFlashcard(2),
                                    keyHint: '2',
                                  ),
                                  const SizedBox(width: 10),
                                  _fsrsPillBtn(
                                    '认识',
                                    const Color(0xFF10B981),
                                    () => _rateFlashcard(4),
                                    keyHint: '3',
                                  ),
                                ],
                              ),
                            ],
                          ],
                        ),
                      ),
                    ),
                  ),
                );
                },
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  Widget _fsrsPillBtn(
    String label,
    Color color,
    VoidCallback onTap, {
    String? keyHint,
  }) {
    return Expanded(
      child: GestureDetector(
        onTap: onTap,
        child: Container(
          padding: const EdgeInsets.symmetric(vertical: 12),
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: color,
            borderRadius: BorderRadius.circular(999),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(
                label,
                style: const TextStyle(
                  color: Colors.white,
                  fontSize: 14.5,
                  fontWeight: FontWeight.w700,
                ),
              ),
              if (keyHint != null)
                KeyHintBadge(
                  label: keyHint,
                  onPrimary: true,
                  margin: const EdgeInsets.only(left: 6),
                  fontSize: 11.0,
                ),
            ],
          ),
        ),
      ),
    );
  }

  /// 8371 / 8372 底部浮动控制条：左侧收藏星标，中间胶囊 [< | ⇄ | >]
  Widget _buildFlashcardBottomBar(Question q, AppPalette p) {
    final fav = q.flags.favorite;
    return Padding(
      padding: const EdgeInsets.fromLTRB(22, 4, 22, 16),
      child: Stack(
        alignment: Alignment.center,
        children: [
          Align(
            alignment: Alignment.centerLeft,
            child: IconButton(
              icon: Icon(
                fav ? Icons.star_rounded : Icons.star_outline_rounded,
                size: 26,
                color: fav ? const Color(0xFFF59E0B) : p.textMuted,
              ),
              onPressed: () => _toggleFavorite(q),
            ),
          ),
          Container(
            padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
            decoration: BoxDecoration(
              color: glassSurfaceColor(p, widget.state.settings.surfaceMode),
              borderRadius: BorderRadius.circular(999),
              boxShadow: [
                BoxShadow(
                  color: Colors.black.withValues(alpha: 0.08),
                  blurRadius: 14,
                  offset: const Offset(0, 4),
                ),
              ],
            ),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                IconButton(
                  icon: const Icon(Icons.chevron_left_rounded, size: 24),
                  color: _index > 0 ? p.textPrimary : p.textMuted,
                  onPressed: _index > 0
                      ? () {
                          setState(() {
                            _flashcardSlideDir = -1;
                            _flashcardSlideDir = -1;
        _index--;
                            _resetPerQuestion();
                          });
                        }
                      : null,
                ),
                const SizedBox(width: 6),
                GestureDetector(
                  onTap: () => setState(() => _flipped = !_flipped),
                  child: Container(
                    width: 44,
                    height: 44,
                    decoration: BoxDecoration(
                      color: const Color(0xFFFACC15),
                      borderRadius: BorderRadius.circular(14),
                    ),
                    alignment: Alignment.center,
                    child: const Icon(
                      Icons.swap_horiz_rounded,
                      color: Color(0xFF1F2937),
                      size: 24,
                    ),
                  ),
                ),
                const SizedBox(width: 6),
                IconButton(
                  icon: const Icon(Icons.chevron_right_rounded, size: 24),
                  color: p.textPrimary,
                  onPressed: _goNext,
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  /// 8369 做题页 & 8377 背题模式主体
  Widget _buildNormalQuizView(
    Question q,
    AppPalette p,
    AppState s,
    bool isMemorize,
  ) {
    final opts = _optionsFor(q);
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    final pillTint = Color.alphaBlend(p.bar.withValues(alpha: 0.12), p.card);
    final showExp = isMemorize
        ? (!_memorizeMaskEnabled || _memorizeRevealed)
        : (_submitted && widget.mode != StudyMode.exam);

    return Center(
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 820),
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 20),
          children: [
            Container(
              padding: const EdgeInsets.all(18),
              decoration: BoxDecoration(
                color: p.card,
                borderRadius: BorderRadius.circular(22),
                boxShadow: [
                  BoxShadow(
                    color: Colors.black.withValues(alpha: 0.04),
                    blurRadius: 12,
                    offset: const Offset(0, 4),
                  ),
                ],
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      Container(
                        padding: const EdgeInsets.symmetric(
                            horizontal: 10, vertical: 4),
                        decoration: BoxDecoration(
                          color: pillTint,
                          borderRadius: BorderRadius.circular(999),
                        ),
                        child: Text(
                          q.type.label,
                          style: TextStyle(
                            fontSize: 12,
                            fontWeight: FontWeight.w700,
                            color: p.bar,
                          ),
                        ),
                      ),
                      if (isMemorize) ...[
                        const SizedBox(width: 8),
                        Container(
                          padding: const EdgeInsets.symmetric(
                              horizontal: 10, vertical: 4),
                          decoration: BoxDecoration(
                            color: p.warning.withValues(alpha: p.isDark ? 0.22 : 0.14),
                            borderRadius: BorderRadius.circular(999),
                          ),
                          child: const Text(
                            '背题模式',
                            style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w700,
                              color: Color(0xFFB45309),
                            ),
                          ),
                        ),
                      ],
                      const Spacer(),
                      _buildFavoritePill(q, p),
                    ],
                  ),
                  const SizedBox(height: 14),
                  ClozeText(
                    text: q.stem,
                    palette: p,
                    fontSize: 17,
                    revealAll: _revealAllCloze,
                    bold: true,
                  surfaceMode: s.settings.surfaceMode,),
                  if (q.images.isNotEmpty)
                    QuestionImageGallery(
                      images: q.images,
                      palette: p,
                      maxHeight: 220,
                    ),

                  // 非选择题：做题模式输入框（8369.jpg）
                  if (!isMemorize && opts.isEmpty) ...[
                    const SizedBox(height: 16),
                    Container(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 14, vertical: 4),
                      decoration: BoxDecoration(
                        color: softTint,
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(
                            color: p.bar.withValues(alpha: 0.14)),
                      ),
                      child: TextField(
                        controller: _inputCtrl,
                        minLines: q.type == QuestionType.shortAnswer ? 3 : 2,
                        maxLines: 6,
                        enabled: !_submitted,
                        style: TextStyle(fontSize: 14.5, color: p.textPrimary),
                        decoration: InputDecoration(
                          hintText: '请输入答案',
                          hintStyle:
                              TextStyle(color: p.textMuted, fontSize: 14.5),
                          border: InputBorder.none,
                        ),
                      ),
                    ),
                  ],

                  // 背题模式遮罩（8377.jpg）
                  if (isMemorize && !showExp) ...[
                    const SizedBox(height: 16),
                    Divider(color: p.line.withValues(alpha: 0.5)),
                    const SizedBox(height: 10),
                    GestureDetector(
                      onTap: () => setState(() => _memorizeRevealed = true),
                      child: Container(
                        height: 148,
                        width: double.infinity,
                        decoration: BoxDecoration(
                          borderRadius: BorderRadius.circular(16),
                          gradient: LinearGradient(
                            begin: Alignment.topLeft,
                            end: Alignment.bottomRight,
                            colors: [
                              pillTint,
                              softTint,
                            ],
                          ),
                          border: Border.all(
                            color: p.bar.withValues(alpha: 0.22),
                          ),
                        ),
                        alignment: Alignment.center,
                        child: Container(
                          padding: const EdgeInsets.symmetric(
                              horizontal: 20, vertical: 10),
                          decoration: BoxDecoration(
                            color: glassSurfaceColor(p, s.settings.surfaceMode),
                            borderRadius: BorderRadius.circular(999),
                            boxShadow: [
                              BoxShadow(
                                color: Colors.black.withValues(alpha: 0.06),
                                blurRadius: 8,
                                offset: const Offset(0, 2),
                              ),
                            ],
                          ),
                          child: Text(
                            '点击揭开答案与解析',
                            style: TextStyle(
                              fontSize: 14,
                              fontWeight: FontWeight.w700,
                              color: p.bar,
                            ),
                          ),
                        ),
                      ),
                    ),
                  ],

                  // 背题/交题后的答案解析
                  if (showExp) ...[
                    const SizedBox(height: 16),
                    Container(
                      width: double.infinity,
                      padding: const EdgeInsets.all(14),
                      decoration: BoxDecoration(
                        color: const Color(0xFFECFDF5),
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(color: const Color(0xFFA7F3D0)),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          if (_submitted &&
                              !isMemorize &&
                              widget.mode != StudyMode.exam)
                            Padding(
                              padding: const EdgeInsets.only(bottom: 6),
                              child: Text(
                                _lastCorrect ? '回答正确 ✓' : '回答有误 ✗',
                                style: TextStyle(
                                  fontWeight: FontWeight.w700,
                                  color: _lastCorrect ? p.success : p.danger,
                                ),
                              ),
                            ),
                          Text(
                            '参考答案：${_answerText(q).isEmpty ? '（暂无）' : _answerText(q)}',
                            style: const TextStyle(
                              fontWeight: FontWeight.w700,
                              color: Color(0xFF047857),
                            ),
                          ),
                          if (_submitted &&
                              !isMemorize &&
                              _lastHesitation != null &&
                              _lastHesitation!.lowConfidence)
                            Padding(
                              padding: const EdgeInsets.only(top: 6),
                              child: PillBadge(
                                text:
                                    '低信心已对 · ${(_lastHesitation!.elapsedMs / 1000).round()}秒 / 改选${_lastHesitation!.changeCount}次',
                                color: const Color(0xFFF59E0B),
                              ),
                            ),
                          if (q.explanation.isNotEmpty) ...[
                            const SizedBox(height: 8),
                            ClozeText(
                              text: q.explanation,
                              palette: p,
                              fontSize: 13.5,
                              revealAll: _revealAllCloze,
                              surfaceMode: s.settings.surfaceMode,
                            ),
                          ],
                          const SizedBox(height: 10),
                          Align(
                            alignment: Alignment.centerLeft,
                            child: OutlinedButton.icon(
                              onPressed: _generatingVariants
                                  ? null
                                  : () async {
                                      setState(() => _generatingVariants = true);
                                      try {
                                        final vars =
                                            await VariantService.generateVariants(
                                          source: q,
                                          provider: s.activeProvider,
                                          count: 2,
                                        );
                                        if (vars.isNotEmpty && mounted) {
                                          setState(() {
                                            _queue.insertAll(
                                                (_index + 1)
                                                    .clamp(0, _queue.length),
                                                vars);
                                          });
                                          ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
                                            SnackBar(
                                              content: Text(
                                                  '已生成 ${vars.length} 道同考点变式题并插入后续队列'),
                                            ),
                                          );
                                        }
                                      } finally {
                                        if (mounted) {
                                          setState(
                                              () => _generatingVariants = false);
                                        }
                                      }
                                    },
                              icon: _generatingVariants
                                  ? const SizedBox(
                                      width: 14,
                                      height: 14,
                                      child: CircularProgressIndicator(
                                          strokeWidth: 2),
                                    )
                                  : const Icon(Icons.alt_route_rounded, size: 16),
                              label: Text(_generatingVariants
                                  ? '生成变式题中…'
                                  : '生成 2 道同考点变式题'),
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],

                  // 背题模式左竖线个人笔记（8377.jpg）
                  if (isMemorize) ...[
                    const SizedBox(height: 16),
                    GestureDetector(
                      onTap: () => _editNoteDialog(q),
                      child: Container(
                        padding: const EdgeInsets.only(left: 12),
                        decoration: BoxDecoration(
                          border: Border(
                            left: BorderSide(
                              color: p.bar.withValues(alpha: 0.45),
                              width: 3,
                            ),
                          ),
                        ),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              mainAxisSize: MainAxisSize.min,
                              crossAxisAlignment: CrossAxisAlignment.center,
                              children: [
                                _PenVectorIcon(size: 13, color: p.bar),
                                const SizedBox(width: 5),
                                Text(
                                  '个人笔记',
                                  style: TextStyle(
                                    fontSize: 12.5,
                                    fontWeight: FontWeight.w700,
                                    color: p.bar,
                                  ),
                                ),
                              ],
                            ),
                            const SizedBox(height: 4),
                            Text(
                              q.note.trim().isEmpty
                                  ? '暂无笔记，点此添加'
                                  : q.note,
                              style: TextStyle(
                                fontSize: 13.5,
                                color: q.note.trim().isEmpty
                                    ? p.textMuted
                                    : p.textPrimary,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ],
                ],
              ),
            ),

            // 选择题选项列表
            if (opts.isNotEmpty) ...[
              const SizedBox(height: 14),
              ...List.generate(opts.length, (dispIdx) {
                final opt = opts[dispIdx];
                final selected = _selectedOrigIndices.contains(opt.origIndex);
                final isAnswer = q.answerIndices.contains(opt.origIndex);

                Color borderColor = p.line;
                Color bg = glassSurfaceColor(p, s.settings.surfaceMode);
                if (showExp && isAnswer) {
                  borderColor = p.success;
                  bg = p.success.withValues(alpha: 0.12);
                } else if (showExp && selected && !isAnswer) {
                  borderColor = p.danger;
                  bg = p.danger.withValues(alpha: 0.12);
                } else if (selected) {
                  borderColor = p.bar;
                  bg = p.bar.withValues(alpha: 0.10);
                }

                return Container(
                  margin: const EdgeInsets.only(bottom: 10),
                  child: GestureDetector(
                    onTap: _submitted || isMemorize
                        ? null
                        : () {
                            setState(() {
                              if (q.type == QuestionType.multipleChoice) {
                                if (selected) {
                                  _selectedOrigIndices.remove(opt.origIndex);
                                } else {
                                  _selectedOrigIndices.add(opt.origIndex);
                                }
                              } else {
                                if (_selectedOrigIndices.isNotEmpty &&
                                    !_selectedOrigIndices.contains(opt.origIndex)) {
                                  _optionChangeCount++;
                                }
                                _selectedOrigIndices
                                  ..clear()
                                  ..add(opt.origIndex);
                              }
                            });
                          },
                    child: Container(
                      padding: const EdgeInsets.all(14),
                      decoration: BoxDecoration(
                        color: bg,
                        borderRadius: BorderRadius.circular(14),
                        border: Border.all(
                          color: borderColor,
                          width: selected || (showExp && isAnswer) ? 1.5 : 0.9,
                        ),
                      ),
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.center,
                        children: [
                          Container(
                            width: 24,
                            height: 24,
                            alignment: Alignment.center,
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: (showExp && isAnswer)
                                  ? p.success
                                  : (showExp && selected && !isAnswer)
                                      ? p.danger
                                      : selected
                                          ? p.bar
                                          : p.line.withValues(alpha: 0.4),
                            ),
                            child: Text(
                              String.fromCharCode(65 + dispIdx),
                              style: TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w700,
                                color: (showExp && isAnswer) ||
                                        (showExp && selected && !isAnswer)
                                    ? Colors.white
                                    : (selected ? onBarColor(p) : p.textPrimary),
                              ),
                            ),
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Text(
                              MarkdownMathView.formatInlineMath(opt.text),
                              style: TextStyle(
                                fontSize: 14.5,
                                color: p.textPrimary,
                                height: 1.45,
                              ),
                            ),
                          ),
                          KeyHintBadge(
                            label: '${dispIdx + 1}',
                            palette: p,
                            margin: const EdgeInsets.only(left: 8),
                          ),
                        ],
                      ),
                    ),
                  ),
                );
              }),
            ],
          ],
        ),
      ),
    );
  }

  /// 8369 / 8377 底部双胶囊按钮：上一题 | 提交答案（或下一题）
  Widget _buildQuizBottomBar(Question q, AppPalette p, bool isMemorize) {
    final canPrev = _index > 0;
    final rightLabel = isMemorize
        ? (_index + 1 >= _queue.length ? '完成背题' : '下一题')
        : (_submitted
            ? (_index + 1 >= _queue.length ? '交卷查看结果' : '下一题')
            : '提交答案');

    final adaptive = AdaptiveLayout.of(context);
    return Container(
      padding: EdgeInsets.fromLTRB(
        adaptive.horizontalPadding,
        10,
        adaptive.horizontalPadding,
        14,
      ),
      color: glassSurfaceColor(p, widget.state.settings.surfaceMode),
      child: AdaptiveCenter(
        maxWidth: adaptive.quizMaxWidth,
        child: Row(
          children: [
            Expanded(
              flex: 4,
              child: GestureDetector(
                onTap: canPrev
                    ? () {
                        setState(() {
                          _flashcardSlideDir = -1;
                          _flashcardSlideDir = -1;
        _index--;
                          _resetPerQuestion();
                        });
                      }
                    : null,
                child: Container(
                  padding: const EdgeInsets.symmetric(vertical: 14),
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: p.line.withValues(alpha: 0.45),
                    borderRadius: BorderRadius.circular(999),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        '上一题',
                        style: TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: canPrev ? p.textPrimary : p.textMuted,
                        ),
                      ),
                      KeyHintBadge(
                        label: '←',
                        palette: p,
                        margin: const EdgeInsets.only(left: 6),
                        fontSize: 11.0,
                      ),
                    ],
                  ),
                ),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              flex: 7,
              child: GestureDetector(
                onTap: () {
                  if (isMemorize || _submitted) {
                    _goNext();
                  } else {
                    _submitCurrent();
                  }
                },
                child: Container(
                  padding: const EdgeInsets.symmetric(vertical: 14),
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: p.bar,
                    borderRadius: BorderRadius.circular(999),
                  ),
                  child: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        rightLabel,
                        style: const TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: Colors.white,
                        ),
                      ),
                      const KeyHintBadge(
                        label: 'Space',
                        onPrimary: true,
                        margin: EdgeInsets.only(left: 8),
                        fontSize: 11.0,
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }

  void _openAnswerSheet() {
    final p = widget.state.palette;
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: p.card,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(22)),
      ),
      builder: (ctx) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.fromLTRB(18, 0, 18, 18),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              AppSheetHandle(palette: p),
              Row(
                children: [
                  Text(
                    '答题卡（${_index + 1}/${_queue.length}）',
                    style: TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.w700,
                      color: p.textPrimary,
                    ),
                  ),
                  const Spacer(),
                  IconButton(
                    icon: const Icon(Icons.close_rounded),
                    onPressed: () => Navigator.pop(ctx),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              ConstrainedBox(
                constraints: const BoxConstraints(maxHeight: 320),
                child: GridView.builder(
                  shrinkWrap: true,
                  itemCount: _queue.length,
                  gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                    crossAxisCount: 6,
                    mainAxisSpacing: 8,
                    crossAxisSpacing: 8,
                  ),
                  itemBuilder: (_, idx) {
                    final active = idx == _index;
                    final res = _answeredResultByIndex[idx];
                    Color bg = p.bg;
                    Color fg = p.textPrimary;
                    if (active) {
                      bg = p.bar;
                      fg = onBarColor(p);
                    } else if (res == true) {
                      bg = p.success.withValues(alpha: 0.16);
                      fg = p.success;
                    } else if (res == false) {
                      bg = p.danger.withValues(alpha: 0.16);
                      fg = p.danger;
                    }
                    return GestureDetector(
                      onTap: () {
                        Navigator.pop(ctx);
                        setState(() {
                          _index = idx;
                          _resetPerQuestion();
                        });
                      },
                      child: Container(
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: bg,
                          borderRadius: BorderRadius.circular(10),
                          border: Border.all(
                            color: active ? p.bar : p.line,
                          ),
                        ),
                        child: Text(
                          '${idx + 1}',
                          style: TextStyle(
                            fontSize: 13.5,
                            fontWeight: FontWeight.w700,
                            color: fg,
                          ),
                        ),
                      ),
                    );
                  },
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Future<void> _editNoteDialog(Question q) async {
    final saved = await showAppInputDialog(
      context: context,
      palette: widget.state.palette,
      title: '个人笔记',
      initialValue: q.note,
      hintText: '输入个人笔记…',
      minLines: 3,
      maxLines: 6,
      confirmText: '保存',
    );
    if (saved != null) {
      final updated = q.copyWith(note: saved.trim());
      await widget.state.updateQuestion(widget.bank.id, updated);
      if (mounted) setState(() => _queue[_index] = updated);
    }
  }

  void _handleKeyEvent(KeyEvent event) {
    if (event is! KeyDownEvent) return;
    KeyboardHintService.instance.markUsed();
    final primary = FocusManager.instance.primaryFocus;
    if (primary?.context?.widget is EditableText) return;

    final key = event.logicalKey;
    if (key == LogicalKeyboardKey.keyF) {
      _toggleFavorite(_current);
      return;
    }
    if (key == LogicalKeyboardKey.keyG) {
      _openAnswerSheet();
      return;
    }
    if (key == LogicalKeyboardKey.keyM || key == LogicalKeyboardKey.keyH) {
      _openAiTutorSheet();
      return;
    }
    final q = _current;
    final isFlashcard = widget.mode == StudyMode.flashcard;
    final isMemorize = widget.mode == StudyMode.memorize;

    if (key == LogicalKeyboardKey.escape) {
      if (_showScratchpad) {
        setState(() => _showScratchpad = false);
      } else {
        Navigator.maybePop(context);
      }
      return;
    }
    if (key == LogicalKeyboardKey.keyR) {
      setState(() => _revealAllCloze = !_revealAllCloze);
      return;
    }
    if (key == LogicalKeyboardKey.arrowLeft && _index > 0) {
      setState(() {
        _flashcardSlideDir = -1;
        _index--;
        _resetPerQuestion();
      });
      return;
    }
    if (key == LogicalKeyboardKey.arrowRight &&
        (isMemorize || _submitted || isFlashcard)) {
      _goNext();
      return;
    }
    if (key == LogicalKeyboardKey.space || key == LogicalKeyboardKey.enter) {
      if (isFlashcard) {
        setState(() => _flipped = !_flipped);
      } else if (isMemorize || _submitted) {
        _goNext();
      } else if (_selectedOrigIndices.isNotEmpty || q.options.isEmpty) {
        _submitCurrent();
      }
      return;
    }

    if (isFlashcard) {
      if (_flipped) {
        if (key == LogicalKeyboardKey.digit1) _rateFlashcard(1);
        if (key == LogicalKeyboardKey.digit2) _rateFlashcard(2);
        if (key == LogicalKeyboardKey.digit3 || key == LogicalKeyboardKey.digit4) {
          _rateFlashcard(4);
        }
      }
      return;
    }

    if (!_submitted && !isMemorize && q.options.isNotEmpty) {
      final opts = _optionsFor(q);
      final letterKeys = [
        LogicalKeyboardKey.keyA,
        LogicalKeyboardKey.keyB,
        LogicalKeyboardKey.keyC,
        LogicalKeyboardKey.keyD,
        LogicalKeyboardKey.keyE,
        LogicalKeyboardKey.keyF,
      ];
      final digitKeys = [
        LogicalKeyboardKey.digit1,
        LogicalKeyboardKey.digit2,
        LogicalKeyboardKey.digit3,
        LogicalKeyboardKey.digit4,
        LogicalKeyboardKey.digit5,
        LogicalKeyboardKey.digit6,
      ];
      int idx = letterKeys.indexOf(key);
      if (idx < 0) idx = digitKeys.indexOf(key);
      if (idx >= 0 && idx < opts.length) {
        final orig = opts[idx].origIndex;
        setState(() {
          if (q.type == QuestionType.multipleChoice) {
            if (!_selectedOrigIndices.add(orig)) {
              _selectedOrigIndices.remove(orig);
            }
          } else {
            _selectedOrigIndices
              ..clear()
              ..add(orig);
          }
        });
      }
    }
  }

  Future<void> _rateFlashcard(int grade) async {
    final q = _current;
    _answeredTotal++;
    final ok = grade >= 3;
    _answeredResultByIndex[_index] = ok;
    if (ok) {
      _correctTotal++;
    } else if (!_wrongQuestions.any((x) => x.id == q.id)) {
      _wrongQuestions.add(q);
    }
    await widget.state.recordAnswer(
      bankId: widget.bank.id,
      questionId: q.id,
      isCorrect: ok,
      overrideGrade: grade,
    );
    _goNext();
  }

  Future<void> _submitCurrent() async {
    final q = _current;
    bool correct = false;
    if (q.options.isNotEmpty) {
      final ans = q.answerIndices.toSet();
      correct = ans.isNotEmpty &&
          _selectedOrigIndices.isNotEmpty &&
          ans.length == _selectedOrigIndices.length &&
          ans.containsAll(_selectedOrigIndices);
    } else {
      final userText = _inputCtrl.text.trim().toLowerCase();
      correct = userText.isNotEmpty &&
          q.correctAnswers.any((a) {
            final target = a.trim().toLowerCase();
            return target.isNotEmpty && userText.contains(target);
          });
    }

    _answeredTotal++;
    _answeredResultByIndex[_index] = correct;
    if (correct) {
      _correctTotal++;
    } else if (!_wrongQuestions.any((x) => x.id == q.id)) {
      _wrongQuestions.add(q);
    }

    await widget.state.recordAnswer(
      bankId: widget.bank.id,
      questionId: q.id,
      isCorrect: correct,
    );

    if (!correct && widget.mode == StudyMode.drill) {
      final cnt = _requeueCounts[q.id] ?? 0;
      if (cnt < 3) {
        _requeueCounts[q.id] = cnt + 1;
        _queue.insert((_index + 4).clamp(0, _queue.length), q);
        if (mounted) {
          ScaffoldMessenger.of(context)..clearSnackBars()..showSnackBar(
            const SnackBar(content: Text('答错了，已安排在 3 题后重现强化')),
          );
        }
      }
    }

    final elapsed = DateTime.now().millisecondsSinceEpoch - _questionShownAtMs;
    final hRec = await HesitationService.record(
      bankId: widget.bank.id,
      questionId: q.id,
      elapsedMs: elapsed,
      changeCount: _optionChangeCount,
      isCorrect: correct,
    );
    if (!mounted) return;
    setState(() {
      _submitted = true;
      _lastCorrect = correct;
      _lastHesitation = hRec;
    });
    if (widget.mode == StudyMode.exam) _goNext();
  }

  void _resetPerQuestion() {
    _selectedOrigIndices.clear();
    _inputCtrl.clear();
    _submitted = false;
    _lastCorrect = false;
    _questionShownAtMs = DateTime.now().millisecondsSinceEpoch;
    _optionChangeCount = 0;
    _lastHesitation = null;
    _flipped = false;
    _memorizeRevealed = !_memorizeMaskEnabled;
    if (_index >= 0 && _index < _queue.length) {
      _viewedIds.add(_queue[_index].id);
    }
  }

  Future<void> _goNext() async {
    if (_index + 1 >= _queue.length) {
      final dur = DateTime.now().difference(_startedAt).inSeconds;
      final rec = PracticeRecord(
        id: 'rec_${DateTime.now().millisecondsSinceEpoch}',
        bankId: widget.bank.id,
        bankTitle: widget.bank.title,
        mode: widget.mode,
        total: _answeredTotal == 0 ? _queue.length : _answeredTotal,
        correct: _correctTotal,
        durationSeconds: dur,
        finishedAt: DateTime.now().millisecondsSinceEpoch,
      );
      await widget.state.addPracticeRecord(rec);
      if (!mounted) return;
      Navigator.pushReplacement(
        context,
        MaterialPageRoute(
          builder: (_) => ResultScreen(
            state: widget.state,
            bank: widget.bank,
            record: rec,
            wrongQuestions: _wrongQuestions,
          ),
        ),
      );
      return;
    }

    setState(() {
      _flashcardSlideDir = 1;
      _index++;
      _resetPerQuestion();
    });
  }

  void _openAiTutorSheet() {
    final p = widget.state.palette;
    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: p.card,
      shape: const RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
      ),
      builder: (_) => _AiTutorSheet(
        state: widget.state,
        bankId: widget.bank.id,
        question: _current,
        questionNumber: _index + 1,
        isFlashcard: widget.mode == StudyMode.flashcard,
        onQuestionUpdated: (updated) {
          if (!mounted) return;
          setState(() {
            if (_index >= 0 && _index < _queue.length) {
              _queue[_index] = updated;
            }
          });
        },
      ),
    );
  }
}

class _ChatMsg {
  final bool isUser;
  final String text;
  final String reasoning;
  final bool isError;
  final bool showReasoning;
  const _ChatMsg({
    required this.isUser,
    required this.text,
    this.reasoning = '',
    this.isError = false,
    this.showReasoning = false,
  });

  _ChatMsg copyWith({
    String? text,
    String? reasoning,
    bool? isError,
    bool? showReasoning,
  }) =>
      _ChatMsg(
        isUser: isUser,
        text: text ?? this.text,
        reasoning: reasoning ?? this.reasoning,
        isError: isError ?? this.isError,
        showReasoning: showReasoning ?? this.showReasoning,
      );
}

/// 8374.jpg + 聊天气泡版：AI 解析助手底部面板
class _AiTutorSheet extends StatefulWidget {
  final AppState state;
  final String bankId;
  final Question question;
  final int questionNumber;
  final bool isFlashcard;
  final ValueChanged<Question>? onQuestionUpdated;
  const _AiTutorSheet({
    required this.state,
    required this.bankId,
    required this.question,
    required this.questionNumber,
    this.isFlashcard = false,
    this.onQuestionUpdated,
  });

  @override
  State<_AiTutorSheet> createState() => _AiTutorSheetState();
}

class _AiTutorSheetState extends State<_AiTutorSheet> {
  final _ctrl = TextEditingController();
  final _scrollCtrl = ScrollController();
  final List<_ChatMsg> _messages = [];
  bool _loading = false;
  late String _selectedProviderId;
  late String _selectedModel;

  @override
  void initState() {
    super.initState();
    final ap = widget.state.activeProvider;
    _selectedProviderId = ap.id;
    _selectedModel = ap.model;
  }

  @override
  void dispose() {
    _ctrl.dispose();
    _scrollCtrl.dispose();
    super.dispose();
  }

  LlmProvider get _effectiveProvider {
    final prov = widget.state.providers.firstWhere(
      (e) => e.id == _selectedProviderId,
      orElse: () => widget.state.activeProvider,
    );
    return _selectedModel.isNotEmpty
        ? prov.copyWith(model: _selectedModel)
        : prov;
  }

  bool get _hasConfiguredModel =>
      _effectiveProvider.apiKey.trim().isNotEmpty;

  void _scrollToBottom() {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (_scrollCtrl.hasClients) {
        _scrollCtrl.animateTo(
          _scrollCtrl.position.maxScrollExtent,
          duration: const Duration(milliseconds: 220),
          curve: Curves.easeOut,
        );
      }
    });
  }

  String _friendlyError(Object err) {
    final raw = err.toString();
    if (raw.contains('MODEL_NOT_AVAILABLE') || raw.contains('模型不可用')) {
      return '当前模型「$_selectedModel」暂不可用，请在下方切换其他模型后重试。';
    }
    if (raw.contains('401') || raw.contains('invalid_api_key')) {
      return 'API Key 无效或已过期，请前往「模型设置」检查配置。';
    }
    if (raw.contains('429') || raw.contains('rate_limit')) {
      return '请求过于频繁或额度不足，请稍后再试或切换其他模型。';
    }
    final clean = raw.replaceFirst(RegExp(r'^Exception:\s*'), '');
    return clean.length > 180 ? '${clean.substring(0, 180)}…' : clean;
  }

  bool _clozeLoading = false;

  Future<void> _generateLiveCloze() async {
    if (_clozeLoading || _loading) return;
    final q = widget.question;
    final aiIdx = _messages.length + 1;
    setState(() {
      _clozeLoading = true;
      _loading = true;
      _messages.add(const _ChatMsg(isUser: true, text: '自动提取重点并生成挖空遮罩'));
      _messages.add(const _ChatMsg(isUser: false, text: '正在分析重点并实时更新卡片…'));
    });
    _scrollToBottom();

    try {
      final rawStem = ClozeParser.stripCloze(q.stem);
      final rawExp = ClozeParser.stripCloze(q.explanation);
      final res = await LlmClientService.chat(
        provider: _effectiveProvider,
        systemPrompt:
            '你是学习记忆助手。请从给定闪卡内容中提取最核心的考点词/短语，用 {{c1::答案::提示}} 语法标注挖空遮罩。'
            '直接输出严格合法的 JSON（不要 markdown 代码块）：{"stem":"带挖空标记的题干","explanation":"带挖空标记的解析（原解析为空则留空）"}。',
        userPrompt: '原题干：$rawStem\n原解析：$rawExp',
        maxTokens: 1200,
      );
      await widget.state.logUsage(provider: _effectiveProvider, resp: res);

      final text = res.text.trim();
      final match = RegExp(r'\{[\s\S]*\}').firstMatch(text);
      if (match == null) {
        throw Exception('未识别到有效的挖空 JSON 返回');
      }
      final map = jsonDecode(match.group(0)!) as Map<String, dynamic>;
      final newStem = (map['stem'] ?? '').toString().trim();
      final newExp = (map['explanation'] ?? q.explanation).toString().trim();
      if (newStem.isEmpty || !newStem.contains('{{c')) {
        throw Exception('模型未生成有效的 {{c1::答案::提示}} 挖空遮罩');
      }

      final updated = q.copyWith(stem: newStem, explanation: newExp);
      await widget.state.updateQuestion(widget.bankId, updated);
      widget.onQuestionUpdated?.call(updated);

      if (mounted && aiIdx < _messages.length) {
        setState(() {
          _messages[aiIdx] = _ChatMsg(
            isUser: false,
            text: '已实时更新当前闪卡的挖空遮罩（无需重新生成题库）！关闭窗口即可点击遮罩背诵。\n\n预览：$newStem',
          );
        });
      }
    } catch (e) {
      if (mounted && aiIdx < _messages.length) {
        setState(() {
          _messages[aiIdx] = _ChatMsg(
            isUser: false,
            text: _friendlyError(e),
            isError: true,
          );
        });
      }
    } finally {
      if (mounted) {
        setState(() {
          _clozeLoading = false;
          _loading = false;
        });
        _scrollToBottom();
      }
    }
  }

  Future<void> _generateFullBankCloze(int aiIdx) async {
    final bank = widget.state.banks.where((b) => b.id == widget.bankId).firstOrNull;
    if (bank == null || bank.questions.isEmpty) {
      if (mounted && aiIdx < _messages.length) {
        setState(() {
          _messages[aiIdx] = const _ChatMsg(isUser: false, text: '未找到当前题库内容。', isError: true);
          _loading = false;
        });
      }
      return;
    }

    final qs = bank.questions;
    int updatedCount = 0;
    const batchSize = 5;
    try {
      for (int start = 0; start < qs.length; start += batchSize) {
        if (!mounted) return;
        final end = math.min(qs.length, start + batchSize);
        final batch = qs.sublist(start, end);
        setState(() {
          _messages[aiIdx] = _ChatMsg(
            isUser: false,
            text: '正在批量生成挖空遮罩（${start + 1}-$end / ${qs.length}）…',
          );
        });

        final payload = batch
            .map((q) => {
                  'id': q.id,
                  'stem': ClozeParser.stripCloze(q.stem),
                  'explanation': ClozeParser.stripCloze(q.explanation),
                })
            .toList();

        final res = await LlmClientService.chat(
          provider: _effectiveProvider,
          systemPrompt:
              '你是挖空遮罩生成引擎。请为输入数组中的每道题提取关键背诵词并用 {{c1::答案::提示}} 包裹，'
              '直接返回严格合法的 JSON 数组，不要输出任何额外文字或 markdown：'
              '[{"id":"...","stem":"...","explanation":"..."}]',
          userPrompt: jsonEncode(payload),
          maxTokens: 3000,
        );
        await widget.state.logUsage(provider: _effectiveProvider, resp: res);

        final raw = res.text.trim();
        final sIdx = raw.indexOf('[');
        final eIdx = raw.lastIndexOf(']');
        if (sIdx >= 0 && eIdx > sIdx) {
          final decoded = jsonDecode(raw.substring(sIdx, eIdx + 1));
          if (decoded is List) {
            for (final item in decoded) {
              if (item is! Map) continue;
              final qid = (item['id'] ?? '').toString();
              final orig = batch.where((x) => x.id == qid).firstOrNull;
              if (orig == null) continue;
              final newStem = (item['stem'] ?? orig.stem).toString().trim();
              final newExp = (item['explanation'] ?? orig.explanation).toString().trim();
              if (newStem.contains('{{c') || newExp.contains('{{c')) {
                final updated = orig.copyWith(stem: newStem, explanation: newExp);
                await widget.state.updateQuestion(widget.bankId, updated);
                if (orig.id == widget.question.id) {
                  widget.onQuestionUpdated?.call(updated);
                }
                updatedCount++;
              }
            }
          }
        }
      }
      if (mounted && aiIdx < _messages.length) {
        setState(() {
          _messages[aiIdx] = _ChatMsg(
            isUser: false,
            text: '已完成整个题库的挖空遮罩设置，共更新 $updatedCount / ${qs.length} 道题。',
          );
        });
      }
    } catch (e) {
      if (mounted && aiIdx < _messages.length) {
        setState(() {
          _messages[aiIdx] = _ChatMsg(
            isUser: false,
            text: '批量生成中断（已更新 $updatedCount 题）：${_friendlyError(e)}',
            isError: true,
          );
        });
      }
    } finally {
      if (mounted) {
        setState(() => _loading = false);
        _scrollToBottom();
      }
    }
  }

  Future<void> _ask([String? preset]) async {
    final prompt = (preset ?? _ctrl.text).trim();
    if (prompt.isEmpty || _loading) return;
    _ctrl.clear();

    final aiIdx = _messages.length + 1;
    setState(() {
      _loading = true;
      _messages.add(_ChatMsg(isUser: true, text: prompt));
      _messages.add(const _ChatMsg(isUser: false, text: ''));
    });
    _scrollToBottom();

    final isFullBankCloze = RegExp(r'(整个|全部|所有|整套|全库|批量)').hasMatch(prompt) &&
        RegExp(r'(挖空|遮罩|显隐)').hasMatch(prompt);
    if (isFullBankCloze) {
      await _generateFullBankCloze(aiIdx);
      return;
    }

    // 拼接简短上下文支持多轮追问
    final historyBuf = StringBuffer();
    final recent = _messages.take(math.max(0, _messages.length - 2)).toList();
    for (final m in recent.length > 6 ? recent.sublist(recent.length - 6) : recent) {
      if (m.isError || m.text.trim().isEmpty) continue;
      historyBuf.writeln('${m.isUser ? "学生" : "导师"}：${m.text.trim()}');
    }

    try {
      final q = widget.question;
      final res = await LlmClientService.chat(
        provider: _effectiveProvider,
        systemPrompt: '你是耐心的学习导师，请用简洁清晰的中文讲解题目，公式使用标准 LaTeX \$...\$ 格式。',
        userPrompt:
            '题干：${ClozeParser.stripCloze(q.stem)}\n'
            '选项：${q.options.join(' | ')}\n'
            '${historyBuf.isNotEmpty ? "对话历史：\n$historyBuf\n" : ""}'
            '学生最新提问：$prompt',
        onTextDelta: (d) {
          if (!mounted || aiIdx >= _messages.length) return;
          setState(() {
            final cur = _messages[aiIdx];
            _messages[aiIdx] = cur.copyWith(text: cur.text + d);
          });
          _scrollToBottom();
        },
        onReasoningDelta: (d) {
          if (!mounted || aiIdx >= _messages.length) return;
          setState(() {
            final cur = _messages[aiIdx];
            _messages[aiIdx] = cur.copyWith(reasoning: cur.reasoning + d);
          });
        },
      );
      if (mounted && aiIdx < _messages.length && _messages[aiIdx].text.isEmpty) {
        setState(() {
          _messages[aiIdx] = _messages[aiIdx].copyWith(
            text: res.text,
            reasoning: res.reasoning,
          );
        });
      }
      await widget.state.logUsage(provider: _effectiveProvider, resp: res);
    } catch (e) {
      if (mounted && aiIdx < _messages.length) {
        setState(() {
          _messages[aiIdx] = _messages[aiIdx].copyWith(
            text: _friendlyError(e),
            isError: true,
          );
        });
      }
    } finally {
      if (mounted) {
        setState(() => _loading = false);
        _scrollToBottom();
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final p = widget.state.palette;
    final softTint = Color.alphaBlend(p.bar.withValues(alpha: 0.08), p.card);
    final q = widget.question;

    return Padding(
      padding: EdgeInsets.fromLTRB(
        18,
        0,
        18,
        MediaQuery.of(context).viewInsets.bottom + 18,
      ),
      child: SizedBox(
        height: MediaQuery.of(context).size.height * 0.72,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            AppSheetHandle(palette: p),
            // 顶部标题栏
            Row(
              children: [
                Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Icon(Icons.auto_awesome_rounded,
                            size: 18, color: p.textPrimary),
                        const SizedBox(width: 6),
                        Text(
                          widget.isFlashcard ? 'AI 助手' : 'AI 解析助手',
                          style: TextStyle(
                            fontSize: 17,
                            fontWeight: FontWeight.w800,
                            color: p.textPrimary,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '第 ${widget.questionNumber} 题 · ${q.type.label}',
                      style: TextStyle(fontSize: 12.5, color: p.textMuted),
                    ),
                  ],
                ),
                const Spacer(),
                GestureDetector(
                  onTap: () => Navigator.pop(context),
                  child: Container(
                    width: 34,
                    height: 34,
                    decoration: BoxDecoration(
                      color: softTint,
                      shape: BoxShape.circle,
                    ),
                    alignment: Alignment.center,
                    child: Icon(Icons.close_rounded,
                        size: 18, color: p.textSecondary),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 10),
            Divider(height: 1, color: p.line.withValues(alpha: 0.5)),
            const SizedBox(height: 10),
            if (widget.isFlashcard) ...[
              Wrap(
                spacing: 8,
                runSpacing: 6,
                children: [
                  GestureDetector(
                    onTap: _generateLiveCloze,
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                          horizontal: 12, vertical: 6),
                      decoration: BoxDecoration(
                        color: p.bar.withValues(alpha: 0.14),
                        borderRadius: BorderRadius.circular(999),
                        border: Border.all(
                            color: p.bar.withValues(alpha: 0.3)),
                      ),
                      child: Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Icon(Icons.auto_fix_high_rounded,
                              size: 14, color: p.bar),
                          const SizedBox(width: 5),
                          Text(
                            _clozeLoading ? '生成遮罩中…' : '一键生成挖空遮罩',
                            style: TextStyle(
                              fontSize: 12,
                              fontWeight: FontWeight.w700,
                              color: p.bar,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 8),
            ],

            // 未配置模型提示横幅
            if (!_hasConfiguredModel)
              GestureDetector(
                onTap: () {
                  Navigator.pop(context);
                  Navigator.push(
                    context,
                    MaterialPageRoute(
                      builder: (_) => LlmSettingsScreen(state: widget.state),
                    ),
                  );
                },
                child: Container(
                  margin: const EdgeInsets.only(bottom: 10),
                  padding:
                      const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
                  decoration: BoxDecoration(
                    color: p.warning.withValues(alpha: p.isDark ? 0.22 : 0.14),
                    borderRadius: BorderRadius.circular(14),
                  ),
                  child: Center(
                    child: Text(
                      '尚未配置可用模型，点击前往「模型设置」配置 ›',
                      style: TextStyle(
                        fontSize: 13,
                        fontWeight: FontWeight.w700,
                        color: p.warning,
                      ),
                    ),
                  ),
                ),
              ),

            // 聊天气泡列表（我的提问在右侧，AI 回答在左侧）
            Expanded(
              child: _messages.isEmpty
                  ? Center(
                      child: Text(
                        '输入你对这道题的疑惑点，开启对话讲解',
                        textAlign: TextAlign.center,
                        style: TextStyle(fontSize: 13.5, color: p.textMuted),
                      ),
                    )
                  : ListView.builder(
                      controller: _scrollCtrl,
                      padding: const EdgeInsets.symmetric(vertical: 4),
                      itemCount: _messages.length,
                      itemBuilder: (ctx, i) {
                        final msg = _messages[i];
                        if (msg.isUser) {
                          return Align(
                            alignment: Alignment.centerRight,
                            child: Container(
                              margin: const EdgeInsets.only(
                                  left: 52, bottom: 12),
                              padding: const EdgeInsets.symmetric(
                                  horizontal: 14, vertical: 10),
                              decoration: BoxDecoration(
                                color: p.bar,
                                borderRadius: const BorderRadius.only(
                                  topLeft: Radius.circular(18),
                                  topRight: Radius.circular(18),
                                  bottomLeft: Radius.circular(18),
                                  bottomRight: Radius.circular(4),
                                ),
                              ),
                              child: Text(
                                msg.text,
                                style: TextStyle(
                                  fontSize: 14,
                                  height: 1.45,
                                  color: onBarColor(p),
                                ),
                              ),
                            ),
                          );
                        }
                        // 左侧 AI 回答气泡
                        return Align(
                          alignment: Alignment.centerLeft,
                          child: Container(
                            margin: const EdgeInsets.only(
                                right: 36, bottom: 12),
                            padding: const EdgeInsets.symmetric(
                                horizontal: 14, vertical: 10),
                            decoration: BoxDecoration(
                              color: msg.isError
                                  ? p.danger.withValues(alpha: 0.10)
                                  : softTint,
                              borderRadius: const BorderRadius.only(
                                topLeft: Radius.circular(18),
                                topRight: Radius.circular(18),
                                bottomLeft: Radius.circular(4),
                                bottomRight: Radius.circular(18),
                              ),
                              border: msg.isError
                                  ? Border.all(
                                      color: p.danger.withValues(alpha: 0.35))
                                  : null,
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              mainAxisSize: MainAxisSize.min,
                              children: [
                                if (msg.reasoning.isNotEmpty)
                                  GestureDetector(
                                    onTap: () => setState(() {
                                      _messages[i] = msg.copyWith(
                                          showReasoning: !msg.showReasoning);
                                    }),
                                    child: Padding(
                                      padding: const EdgeInsets.only(bottom: 6),
                                      child: Row(
                                        mainAxisSize: MainAxisSize.min,
                                        children: [
                                          Icon(
                                            msg.showReasoning
                                                ? Icons.expand_less
                                                : Icons.expand_more,
                                            size: 16,
                                            color: p.textMuted,
                                          ),
                                          const SizedBox(width: 2),
                                          Text(
                                            msg.showReasoning
                                                ? '收起思考过程'
                                                : '思考过程 (${msg.reasoning.length} 字)',
                                            style: TextStyle(
                                              fontSize: 11.5,
                                              fontWeight: FontWeight.w600,
                                              color: p.textMuted,
                                            ),
                                          ),
                                        ],
                                      ),
                                    ),
                                  ),
                                if (msg.showReasoning &&
                                    msg.reasoning.isNotEmpty)
                                  Container(
                                    margin: const EdgeInsets.only(bottom: 8),
                                    padding: const EdgeInsets.all(8),
                                    decoration: BoxDecoration(
                                      color: p.card.withValues(alpha: 0.6),
                                      borderRadius: BorderRadius.circular(10),
                                    ),
                                    child: Text(
                                      msg.reasoning,
                                      style: TextStyle(
                                        fontSize: 12,
                                        color: p.textMuted,
                                        height: 1.4,
                                      ),
                                    ),
                                  ),
                                if (msg.text.isEmpty && _loading)
                                  SizedBox(
                                    height: 20,
                                    width: 20,
                                    child: CircularProgressIndicator(
                                      strokeWidth: 2,
                                      color: p.bar,
                                    ),
                                  )
                                else if (msg.isError)
                                  Row(
                                    mainAxisSize: MainAxisSize.min,
                                    children: [
                                      Icon(Icons.error_outline_rounded,
                                          size: 16, color: p.danger),
                                      const SizedBox(width: 6),
                                      Flexible(
                                        child: Text(
                                          msg.text,
                                          style: TextStyle(
                                            fontSize: 13,
                                            color: p.danger,
                                            height: 1.45,
                                          ),
                                        ),
                                      ),
                                    ],
                                  )
                                else
                                  MarkdownMathView(
                                    text: msg.text,
                                    palette: p,
                                    fontSize: 13.5,
                                  ),
                              ],
                            ),
                          ),
                        );
                      },
                    ),
            ),

            const SizedBox(height: 8),
            // 对话栏上方模型快速选择条
            SizedBox(
              height: 30,
              child: ListView(
                scrollDirection: Axis.horizontal,
                children: [
                  for (final prov in widget.state.providers)
                    for (final m in prov.allModels)
                      GestureDetector(
                        onTap: () => setState(() {
                          _selectedProviderId = prov.id;
                          _selectedModel = m;
                        }),
                        child: Container(
                          margin: const EdgeInsets.only(right: 6),
                          padding: const EdgeInsets.symmetric(horizontal: 10),
                          alignment: Alignment.center,
                          decoration: BoxDecoration(
                            color: (_selectedProviderId == prov.id &&
                                    _selectedModel == m)
                                ? p.bar
                                : softTint,
                            borderRadius: BorderRadius.circular(999),
                          ),
                          child: Text(
                            m,
                            style: TextStyle(
                              fontSize: 11.5,
                              fontWeight: FontWeight.w600,
                              color: (_selectedProviderId == prov.id &&
                                      _selectedModel == m)
                                  ? onBarColor(p)
                                  : p.textSecondary,
                            ),
                          ),
                        ),
                      ),
                ],
              ),
            ),
            const SizedBox(height: 8),
            // 底部圆角输入框 + 发送按钮
            Row(
              children: [
                Expanded(
                  child: Container(
                    padding: const EdgeInsets.symmetric(horizontal: 16),
                    decoration: BoxDecoration(
                      color: softTint,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: TextField(
                      controller: _ctrl,
                      style: TextStyle(fontSize: 14, color: p.textPrimary),
                      decoration: InputDecoration(
                        hintText: '问问 AI 你的疑惑点...',
                        hintStyle:
                            TextStyle(color: p.textMuted, fontSize: 13.5),
                        border: InputBorder.none,
                      ),
                      onSubmitted: (_) => _ask(),
                    ),
                  ),
                ),
                const SizedBox(width: 10),
                GestureDetector(
                  onTap: _loading ? null : () => _ask(),
                  child: Container(
                    padding: const EdgeInsets.symmetric(
                        horizontal: 20, vertical: 12),
                    decoration: BoxDecoration(
                      color: _loading
                          ? p.bar.withValues(alpha: 0.45)
                          : p.bar,
                      borderRadius: BorderRadius.circular(999),
                    ),
                    child: Text(
                      _loading ? '思考中' : '发送',
                      style: TextStyle(
                        color: onBarColor(p),
                        fontSize: 14,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

/// 矢量钢笔图标（SVG 路径绘制，高度与标题文字对齐）
class _PenVectorIcon extends StatelessWidget {
  final double size;
  final Color color;
  const _PenVectorIcon({required this.size, required this.color});

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: size,
      height: size,
      child: CustomPaint(painter: _PenSvgPainter(color: color)),
    );
  }
}

class _PenSvgPainter extends CustomPainter {
  final Color color;
  const _PenSvgPainter({required this.color});

  @override
  void paint(Canvas canvas, Size size) {
    final w = size.width;
    final h = size.height;
    final stroke = Paint()
      ..color = color
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.35 * (w / 14.0)
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    // 笔身轮廓（类似 Feather edit-3 / pen SVG）
    final body = Path()
      ..moveTo(w * 0.16, h * 0.84)
      ..lineTo(w * 0.24, h * 0.60)
      ..lineTo(w * 0.72, h * 0.12)
      ..cubicTo(w * 0.78, h * 0.06, w * 0.88, h * 0.06, w * 0.92, h * 0.12)
      ..cubicTo(w * 0.96, h * 0.16, w * 0.96, h * 0.24, w * 0.90, h * 0.30)
      ..lineTo(w * 0.42, h * 0.78)
      ..close();
    canvas.drawPath(body, stroke);

    // 笔尖分界线
    canvas.drawLine(
      Offset(w * 0.64, h * 0.20),
      Offset(w * 0.80, h * 0.36),
      stroke,
    );
  }

  @override
  bool shouldRepaint(covariant _PenSvgPainter old) => old.color != color;
}
