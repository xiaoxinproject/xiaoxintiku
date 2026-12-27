import 'package:flutter/material.dart';
import '../theme/app_theme.dart';

/// 增强 Markdown 与公式可读化渲染器：
/// - 支持 GFM 表格（横向滚动 + 线框）
/// - 支持代码块、引用块、标题
/// - 支持 **加粗** / *斜体* / `行内代码`
/// - 支持行内 $...$ 与行间 $$...$$ LaTeX 公式可读化转换
class MarkdownMathView extends StatelessWidget {
  final String text;
  final AppPalette palette;
  final double fontSize;

  const MarkdownMathView({
    super.key,
    required this.text,
    required this.palette,
    this.fontSize = 14,
  });

  static const Map<String, String> _subMap = {
    '0': '₀', '1': '₁', '2': '₂', '3': '₃', '4': '₄',
    '5': '₅', '6': '₆', '7': '₇', '8': '₈', '9': '₉',
    '+': '₊', '-': '₋', '=': '₌', '(': '₍', ')': '₎',
    'a': 'ₐ', 'e': 'ₑ', 'h': 'ₕ', 'i': 'ᵢ', 'j': 'ⱼ',
    'k': 'ₖ', 'l': 'ₗ', 'm': 'ₘ', 'n': 'ₙ', 'o': 'ₒ',
    'p': 'ₚ', 'r': 'ᵣ', 's': 'ₛ', 't': 'ₜ', 'u': 'ᵤ',
    'v': 'ᵥ', 'x': 'ₓ',
  };

  static const Map<String, String> _supMap = {
    '0': '⁰', '1': '¹', '2': '²', '3': '³', '4': '⁴',
    '5': '⁵', '6': '⁶', '7': '⁷', '8': '⁸', '9': '⁹',
    '+': '⁺', '-': '⁻', '=': '⁼', '(': '⁽', ')': '⁾',
    'n': 'ⁿ', 'i': 'ⁱ',
  };

  static String _toSub(String s) => s.split('').map((c) => _subMap[c] ?? c).join();
  static String _toSup(String s) => s.split('').map((c) => _supMap[c] ?? c).join();

  static String prettifyLatex(String raw, {bool stripBraces = true}) {
    var s = raw.trim();
    // 归一化双反斜杠命令（例如 \\frac -> \frac，防止 JSON 双写残留）
    s = s.replaceAllMapped(RegExp(r'\\\\([a-zA-Z]+)'), (m) => '\\${m.group(1)}');
    // 剔除 \left / \right / 间距命令与常见文本包裹
    s = s.replaceAll(RegExp(r'\\(left|right|big|Big|bigg|Bigg)\b'), '');
    s = s.replaceAll(RegExp(r'\\[,;:!]'), ' ');
    s = s.replaceAll(r'\quad', '  ').replaceAll(r'\qquad', '    ');
    s = s.replaceAll(r'\%', '%').replaceAll(r'\$', '\$').replaceAll(r'\_', '_');
    s = s.replaceAll(r'^\circ', '°').replaceAll(r'\circ', '°').replaceAll(r'\degree', '°');
    for (int pass = 0; pass < 4; pass++) {
      s = s.replaceAllMapped(
        RegExp(r'\\(?:text|mathrm|mathbf|mathit|operatorname|boldsymbol|textbf|textit|mathbb)\{([^{}]*)\}'),
        (m) => m.group(1) ?? '',
      );
      s = s.replaceAllMapped(RegExp(r'\\vec\{([^{}]+)\}'), (m) => '${m.group(1) ?? ''}⃗');
      s = s.replaceAllMapped(RegExp(r'\\hat\{([^{}]+)\}'), (m) => '${m.group(1) ?? ''}̂');
      s = s.replaceAllMapped(RegExp(r'\\bar\{([^{}]+)\}'), (m) => '${m.group(1) ?? ''}̄');
      s = s.replaceAllMapped(RegExp(r'\\dot\{([^{}]+)\}'), (m) => '${m.group(1) ?? ''}̇');
      s = s.replaceAllMapped(RegExp(r'\\tilde\{([^{}]+)\}'), (m) => '${m.group(1) ?? ''}̃');
      s = s.replaceAllMapped(
        RegExp(r'\\(?:d?t?frac)\{([^{}]+)\}\{([^{}]+)\}'),
        (m) => '(${m.group(1)})/(${m.group(2)})',
      );
      s = s.replaceAllMapped(
        RegExp(r'\\sqrt\[([^\]]+)\]\{([^{}]+)\}'),
        (m) => '${_toSup(m.group(1) ?? '')}√(${m.group(2)})',
      );
      s = s.replaceAllMapped(
        RegExp(r'\\sqrt\{([^{}]+)\}'),
        (m) => '√(${m.group(1)})',
      );
    }
    // 处理无花括号的 LaTeX 修饰命令（如 \mathbf r、\vec u、\mathrm d）
    s = s.replaceAllMapped(
      RegExp(r'\\(?:mathbf|mathrm|mathit|operatorname|boldsymbol|textbf|textit|mathbb|text)\s+([a-zA-Z0-9]+)'),
      (m) => m.group(1) ?? '',
    );
    s = s.replaceAllMapped(RegExp(r'\\vec\s+([a-zA-Z])'), (m) => '${m.group(1) ?? ''}⃗');
    s = s.replaceAllMapped(RegExp(r'\\hat\s+([a-zA-Z])'), (m) => '${m.group(1) ?? ''}̂');
    s = s.replaceAllMapped(RegExp(r'\\bar\s+([a-zA-Z])'), (m) => '${m.group(1) ?? ''}̄');
    s = s.replaceAllMapped(RegExp(r'\\dot\s+([a-zA-Z])'), (m) => '${m.group(1) ?? ''}̇');
    s = s.replaceAllMapped(RegExp(r'\\tilde\s+([a-zA-Z])'), (m) => '${m.group(1) ?? ''}̃');
    // 常用符号与希腊字母
    s = s
        .replaceAll(r'\cdot', '·')
        .replaceAll(r'\times', '×')
        .replaceAll(r'\div', '÷')
        .replaceAll(r'\pm', '±')
        .replaceAll(r'\mp', '∓')
        .replaceAll(r'\leq', '≤')
        .replaceAll(r'\le', '≤')
        .replaceAll(r'\geq', '≥')
        .replaceAll(r'\ge', '≥')
        .replaceAll(r'\neq', '≠')
        .replaceAll(r'\ne', '≠')
        .replaceAll(r'\approx', '≈')
        .replaceAll(r'\equiv', '≡')
        .replaceAll(r'\propto', '∝')
        .replaceAll(r'\infty', '∞')
        .replaceAll(r'\sum', '∑')
        .replaceAll(r'\prod', '∏')
        .replaceAll(r'\int', '∫')
        .replaceAll(r'\oint', '∮')
        .replaceAll(r'\partial', '∂')
        .replaceAll(r'\nabla', '∇')
        .replaceAll(r'\perp', '⊥')
        .replaceAll(r'\parallel', '∥')
        .replaceAll(r'\angle', '∠')
        .replaceAll(r'\triangle', '△')
        .replaceAll(r'\forall', '∀')
        .replaceAll(r'\exists', '∃')
        .replaceAll(r'\notin', '∉')
        .replaceAll(r'\in', '∈')
        .replaceAll(r'\subseteq', '⊆')
        .replaceAll(r'\subset', '⊂')
        .replaceAll(r'\cup', '∪')
        .replaceAll(r'\cap', '∩')
        .replaceAll(r'\emptyset', '∅')
        .replaceAll(r'\rightarrow', '→')
        .replaceAll(r'\Rightarrow', '⇒')
        .replaceAll(r'\leftrightarrow', '↔')
        .replaceAll(r'\Leftrightarrow', '⇔')
        .replaceAll(r'\to', '→')
        .replaceAll(r'\ln', 'ln')
        .replaceAll(r'\log', 'log')
        .replaceAll(r'\sin', 'sin')
        .replaceAll(r'\cos', 'cos')
        .replaceAll(r'\tan', 'tan')
        .replaceAll(r'\lim', 'lim')
        .replaceAll(r'\max', 'max')
        .replaceAll(r'\min', 'min')
        .replaceAll(r'\alpha', 'α')
        .replaceAll(r'\beta', 'β')
        .replaceAll(r'\gamma', 'γ')
        .replaceAll(r'\delta', 'δ')
        .replaceAll(r'\varepsilon', 'ε')
        .replaceAll(r'\epsilon', 'ε')
        .replaceAll(r'\zeta', 'ζ')
        .replaceAll(r'\eta', 'η')
        .replaceAll(r'\theta', 'θ')
        .replaceAll(r'\kappa', 'κ')
        .replaceAll(r'\lambda', 'λ')
        .replaceAll(r'\mu', 'μ')
        .replaceAll(r'\nu', 'ν')
        .replaceAll(r'\xi', 'ξ')
        .replaceAll(r'\pi', 'π')
        .replaceAll(r'\rho', 'ρ')
        .replaceAll(r'\sigma', 'σ')
        .replaceAll(r'\tau', 'τ')
        .replaceAll(r'\varphi', 'φ')
        .replaceAll(r'\phi', 'φ')
        .replaceAll(r'\psi', 'ψ')
        .replaceAll(r'\omega', 'ω')
        .replaceAll(r'\Gamma', 'Γ')
        .replaceAll(r'\Delta', 'Δ')
        .replaceAll(r'\Theta', 'Θ')
        .replaceAll(r'\Lambda', 'Λ')
        .replaceAll(r'\Pi', 'Π')
        .replaceAll(r'\Sigma', 'Σ')
        .replaceAll(r'\Phi', 'Φ')
        .replaceAll(r'\Psi', 'Ψ')
        .replaceAll(r'\Omega', 'Ω');
    // 上下标转换：_{...} / _x 与 ^{...} / ^x
    s = s.replaceAllMapped(RegExp(r'_\{([^{}]+)\}'), (m) => _toSub(m.group(1) ?? ''));
    s = s.replaceAllMapped(RegExp(r'\^\{([^{}]+)\}'), (m) => _toSup(m.group(1) ?? ''));
    s = s.replaceAllMapped(RegExp(r'_([0-9a-zA-Z+\-])'), (m) => _toSub(m.group(1) ?? ''));
    s = s.replaceAllMapped(RegExp(r'\^([0-9ni+\-])'), (m) => _toSup(m.group(1) ?? ''));
    if (stripBraces) {
      s = s.replaceAll('{', '').replaceAll('}', '');
    }
    return s;
  }

  /// 用于题干、选项与解析的行内公式自动美化：
  /// 兼容 `$...$` / `$$...$$` / `\(...\)` / `\[...\]` 及原始 `sqrt(...)`、`^`、`\` 表达式
  static String formatInlineMath(String raw) {
    if (raw.isEmpty) return raw;
    var s = raw;
    s = s.replaceAllMapped(
      RegExp(r'\$\$([\s\S]+?)\$\$'),
      (m) => prettifyLatex(m.group(1) ?? ''),
    );
    s = s.replaceAllMapped(
      RegExp(r'\\\[([\s\S]+?)\\\]'),
      (m) => prettifyLatex(m.group(1) ?? ''),
    );
    s = s.replaceAllMapped(
      RegExp(r'\\\(([\s\S]+?)\\\)'),
      (m) => prettifyLatex(m.group(1) ?? ''),
    );
    s = s.replaceAllMapped(
      RegExp(r'\$([^$\n]+?)\$'),
      (m) => prettifyLatex(m.group(1) ?? ''),
    );
    if (s.contains('sqrt(') ||
        s.contains('^') ||
        s.contains(r'\frac') ||
        s.contains(r'\sqrt') ||
        s.contains(r'\Delta') ||
        s.contains(r'\lambda') ||
        s.contains(r'\alpha') ||
        s.contains(r'\beta') ||
        s.contains(r'\theta') ||
        s.contains(r'\rho') ||
        s.contains(r'\sigma')) {
      s = s.replaceAll('sqrt(', '√(');
      s = prettifyLatex(s, stripBraces: false);
    }
    return s;
  }

  @override
  Widget build(BuildContext context) {
    final lines = text.replaceAll('\r\n', '\n').split('\n');
    final widgets = <Widget>[];
    int i = 0;

    while (i < lines.length) {
      final line = lines[i];

      // 多行块级公式 $$ ... $$ 或 \[ ... \]
      final trimmedLine = line.trim();
      if (trimmedLine.startsWith(r'$$') && trimmedLine.length >= 2) {
        final buf = <String>[];
        if (trimmedLine.length > 4 && trimmedLine.endsWith(r'$$')) {
          buf.add(trimmedLine.substring(2, trimmedLine.length - 2));
          i++;
        } else {
          final firstRest = trimmedLine.substring(2).trim();
          if (firstRest.isNotEmpty) buf.add(firstRest);
          i++;
          while (i < lines.length) {
            final t = lines[i].trim();
            if (t.endsWith(r'$$')) {
              final before = t.substring(0, t.length - 2).trim();
              if (before.isNotEmpty) buf.add(before);
              i++;
              break;
            }
            buf.add(lines[i]);
            i++;
          }
        }
        widgets.add(Container(
          width: double.infinity,
          margin: const EdgeInsets.symmetric(vertical: 6),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
          decoration: BoxDecoration(
            color: palette.bar.withValues(alpha: palette.isDark ? 0.14 : 0.06),
            borderRadius: BorderRadius.circular(10),
          ),
          child: SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Text(
              prettifyLatex(buf.join(' ')),
              style: TextStyle(
                fontSize: fontSize + 0.5,
                fontStyle: FontStyle.italic,
                fontWeight: FontWeight.w600,
                color: palette.bar,
                height: 1.45,
              ),
            ),
          ),
        ));
        continue;
      }
      if (trimmedLine.startsWith(r'\[') && trimmedLine.length >= 2) {
        final buf = <String>[];
        if (trimmedLine.length > 4 && trimmedLine.endsWith(r'\]')) {
          buf.add(trimmedLine.substring(2, trimmedLine.length - 2));
          i++;
        } else {
          final firstRest = trimmedLine.substring(2).trim();
          if (firstRest.isNotEmpty) buf.add(firstRest);
          i++;
          while (i < lines.length) {
            final t = lines[i].trim();
            if (t.endsWith(r'\]')) {
              final before = t.substring(0, t.length - 2).trim();
              if (before.isNotEmpty) buf.add(before);
              i++;
              break;
            }
            buf.add(lines[i]);
            i++;
          }
        }
        widgets.add(Container(
          width: double.infinity,
          margin: const EdgeInsets.symmetric(vertical: 6),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 9),
          decoration: BoxDecoration(
            color: palette.bar.withValues(alpha: palette.isDark ? 0.14 : 0.06),
            borderRadius: BorderRadius.circular(10),
          ),
          child: SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Text(
              prettifyLatex(buf.join(' ')),
              style: TextStyle(
                fontSize: fontSize + 0.5,
                fontStyle: FontStyle.italic,
                fontWeight: FontWeight.w600,
                color: palette.bar,
                height: 1.45,
              ),
            ),
          ),
        ));
        continue;
      }

      // 代码块
      if (line.trim().startsWith('```')) {
        final buf = <String>[];
        i++;
        while (i < lines.length && !lines[i].trim().startsWith('```')) {
          buf.add(lines[i]);
          i++;
        }
        i++;
        widgets.add(Container(
          width: double.infinity,
          margin: const EdgeInsets.symmetric(vertical: 6),
          padding: const EdgeInsets.all(12),
          decoration: BoxDecoration(
            color: palette.isDark ? const Color(0xFF0E1117) : const Color(0xFFEEF2F6),
            borderRadius: BorderRadius.circular(12),
            border: Border.all(color: palette.line),
          ),
          child: SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Text(
              buf.join('\n'),
              style: TextStyle(
                fontFamily: 'monospace',
                fontSize: fontSize - 1,
                color: palette.textPrimary,
                height: 1.45,
              ),
            ),
          ),
        ));
        continue;
      }

      // GFM 表格检测
      if (line.trim().startsWith('|') &&
          i + 1 < lines.length &&
          RegExp(r'^\|?\s*[-:]+').hasMatch(lines[i + 1].trim())) {
        final rows = <List<String>>[];
        rows.add(_splitTableRow(line));
        i += 2; // 跳过分隔行
        while (i < lines.length && lines[i].trim().startsWith('|')) {
          rows.add(_splitTableRow(lines[i]));
          i++;
        }
        widgets.add(_buildTable(rows));
        continue;
      }

      // 行间公式 $$...$$
      if (line.trim().startsWith(r'$$') && line.trim().endsWith(r'$$') && line.trim().length > 4) {
        final formula = line.trim().substring(2, line.trim().length - 2);
        widgets.add(Container(
          width: double.infinity,
          margin: const EdgeInsets.symmetric(vertical: 6),
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          decoration: BoxDecoration(
            color: palette.bar.withValues(alpha: 0.08),
            borderRadius: BorderRadius.circular(12),
          ),
          child: Center(
            child: Text(
              prettifyLatex(formula),
              style: TextStyle(
                fontSize: fontSize + 1,
                fontWeight: FontWeight.w600,
                color: palette.bar,
                fontStyle: FontStyle.italic,
              ),
            ),
          ),
        ));
        i++;
        continue;
      }

      // 引用块
      if (line.trim().startsWith('>')) {
        widgets.add(Container(
          width: double.infinity,
          margin: const EdgeInsets.symmetric(vertical: 4),
          padding: const EdgeInsets.fromLTRB(12, 8, 12, 8),
          decoration: BoxDecoration(
            border: Border(left: BorderSide(color: palette.bar, width: 3)),
            color: palette.bar.withValues(alpha: 0.05),
          ),
          child: _buildRichLine(line.trim().substring(1).trim(), fontSize),
        ));
        i++;
        continue;
      }

      // 标题
      final hMatch = RegExp(r'^(#{1,4})\s+(.*)$').firstMatch(line.trim());
      if (hMatch != null) {
        final level = hMatch.group(1)!.length;
        final hSize = fontSize + (5 - level) * 1.6;
        widgets.add(Padding(
          padding: const EdgeInsets.only(top: 10, bottom: 4),
          child: Text(
            hMatch.group(2)!,
            style: TextStyle(
              fontSize: hSize,
              fontWeight: FontWeight.w700,
              color: palette.textPrimary,
            ),
          ),
        ));
        i++;
        continue;
      }

      if (line.trim().isEmpty) {
        widgets.add(const SizedBox(height: 6));
      } else {
        widgets.add(Padding(
          padding: const EdgeInsets.symmetric(vertical: 2),
          child: _buildRichLine(line, fontSize),
        ));
      }
      i++;
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: widgets,
    );
  }

  List<String> _splitTableRow(String line) {
    var s = line.trim();
    if (s.startsWith('|')) s = s.substring(1);
    if (s.endsWith('|')) s = s.substring(0, s.length - 1);
    return s.split('|').map((c) => c.trim()).toList();
  }

  Widget _buildTable(List<List<String>> rows) {
    if (rows.isEmpty) return const SizedBox.shrink();
    final cols = rows.first.length;
    return Container(
      margin: const EdgeInsets.symmetric(vertical: 8),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: palette.line),
      ),
      child: SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: DataTable(
          headingRowHeight: 38,
          dataRowMinHeight: 34,
          dataRowMaxHeight: 56,
          columnSpacing: 18,
          headingRowColor: WidgetStateProperty.all(
            palette.bar.withValues(alpha: palette.isDark ? 0.20 : 0.08),
          ),
          border: TableBorder.symmetric(
            inside: BorderSide(color: palette.line, width: 0.6),
          ),
          columns: List.generate(
            cols,
            (c) => DataColumn(
              label: Text(
                rows.first[c],
                style: TextStyle(
                  fontSize: fontSize - 1,
                  fontWeight: FontWeight.w700,
                  color: palette.textPrimary,
                ),
              ),
            ),
          ),
          rows: rows.skip(1).map((r) {
            return DataRow(
              cells: List.generate(
                cols,
                (c) => DataCell(
                  Text(
                    c < r.length ? r[c] : '',
                    style: TextStyle(
                      fontSize: fontSize - 1,
                      color: palette.textSecondary,
                    ),
                  ),
                ),
              ),
            );
          }).toList(),
        ),
      ),
    );
  }

  Widget _buildRichLine(String line, double size) {
    final spans = <InlineSpan>[];
    final tokenRe = RegExp(r'(\*\*[^*]+\*\*|\*[^*]+\*|`[^`]+`|\$\$[\s\S]+?\$\$|\\\[[\s\S]+?\\\]|\\\([\s\S]+?\\\)|\$[^$\n]+\$)');
    int cursor = 0;

    for (final m in tokenRe.allMatches(line)) {
      if (m.start > cursor) {
        spans.add(TextSpan(text: formatInlineMath(line.substring(cursor, m.start))));
      }
      final tok = m.group(0)!;
      if (tok.startsWith('**')) {
        spans.add(TextSpan(
          text: tok.substring(2, tok.length - 2),
          style: const TextStyle(fontWeight: FontWeight.w700),
        ));
      } else if (tok.startsWith('*')) {
        spans.add(TextSpan(
          text: tok.substring(1, tok.length - 1),
          style: const TextStyle(fontStyle: FontStyle.italic),
        ));
      } else if (tok.startsWith('`')) {
        spans.add(TextSpan(
          text: ' ${tok.substring(1, tok.length - 1)} ',
          style: TextStyle(
            fontFamily: 'monospace',
            fontSize: size - 1,
            color: palette.bar,
            backgroundColor: palette.bar.withValues(alpha: 0.10),
          ),
        ));
      } else if (tok.startsWith(r'$$') || tok.startsWith(r'\[') || tok.startsWith(r'\(')) {
        spans.add(TextSpan(
          text: prettifyLatex(tok.substring(2, tok.length - 2)),
          style: TextStyle(
            fontStyle: FontStyle.italic,
            fontWeight: FontWeight.w600,
            color: palette.bar,
          ),
        ));
      } else if (tok.startsWith(r'$')) {
        spans.add(TextSpan(
          text: prettifyLatex(tok.substring(1, tok.length - 1)),
          style: TextStyle(
            fontStyle: FontStyle.italic,
            fontWeight: FontWeight.w600,
            color: palette.bar,
          ),
        ));
      }
      cursor = m.end;
    }
    if (cursor < line.length) {
      spans.add(TextSpan(text: formatInlineMath(line.substring(cursor))));
    }

    return RichText(
      text: TextSpan(
        style: TextStyle(
          fontSize: size,
          color: palette.textPrimary,
          height: 1.55,
        ),
        children: spans,
      ),
    );
  }
}
