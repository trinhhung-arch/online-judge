package dev.oj.problems.infrastructure;

import dev.oj.problems.application.port.StatementRenderer;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.Block;
import org.commonmark.node.CustomBlock;
import org.commonmark.node.Paragraph;
import org.commonmark.node.Text;
import org.commonmark.parser.InlineParser;
import org.commonmark.parser.Parser;
import org.commonmark.parser.SourceLine;
import org.commonmark.parser.SourceLines;
import org.commonmark.parser.beta.InlineContentParser;
import org.commonmark.parser.beta.InlineContentParserFactory;
import org.commonmark.parser.beta.InlineParserState;
import org.commonmark.parser.beta.ParsedInline;
import org.commonmark.parser.beta.Position;
import org.commonmark.parser.beta.Scanner;
import org.commonmark.parser.block.AbstractBlockParser;
import org.commonmark.parser.block.BlockContinue;
import org.commonmark.parser.block.BlockStart;
import org.commonmark.parser.block.MatchedBlockParser;
import org.commonmark.parser.block.ParserState;
import org.commonmark.renderer.html.HtmlRenderer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class CommonMarkStatementRenderer implements StatementRenderer {

    private static final String VERSION = "commonmark-0.32.0+katex-client-2";

    private final Parser parser = Parser.builder()
            .extensions(List.of(TablesExtension.create()))
            .customInlineContentParserFactory(new CongThuc())
            .customBlockParserFactory(CongThucNhieuDong::thu)
            .build();

    private final HtmlRenderer renderer = HtmlRenderer.builder()
            .extensions(List.of(TablesExtension.create()))
            .escapeHtml(true)
            .sanitizeUrls(true)
            .build();

    @Override
    public String render(String markdown) {
        return markdown == null ? "" : renderer.render(parser.parse(markdown));
    }

    @Override
    public String version() {
        return VERSION;
    }

    /**
     * Giữ nguyên từng ký tự giữa hai dấu $ cho KaTeX; để Markdown đọc thì nó nuốt dấu \ của \{ và \\, coi * và _ là in nghiêng.
     * Dấu đóng phải tìm đúng như auto-render.min.js của KaTeX, kể cả khi thiếu dấu đóng thì bỏ luôn phần còn lại của đoạn.
     */
    private static final class CongThuc implements InlineContentParserFactory, InlineContentParser {

        private boolean thieuDauDong;

        @Override
        public Set<Character> getTriggerCharacters() {
            return Set.of('$');
        }

        @Override
        public InlineContentParser create() {
            return new CongThuc();
        }

        @Override
        public ParsedInline tryParse(InlineParserState state) {
            if (thieuDauDong) {
                return ParsedInline.none();
            }
            Scanner chu = state.scanner();
            Position dau = chu.position();
            String moc = chu.next("$$") ? "$$" : "$";
            if (moc.length() == 1) {
                chu.next();
            }
            int ngoac = 0;
            while (chu.hasNext()) {
                if (ngoac <= 0 && chu.next(moc)) {
                    return ParsedInline.of(
                            new Text(chu.getSource(dau, chu.position()).getContent()), chu.position());
                }
                switch (chu.peek()) {
                    case '\\' -> chu.next();
                    case '{' -> ngoac++;
                    case '}' -> ngoac--;
                    default -> { }
                }
                chu.next();
            }
            thieuDauDong = true;
            return ParsedInline.none();
        }
    }

    /** Từ dòng mở đầu bằng $$ tới dòng có $$ đóng là một đoạn, dù giữa chừng có dòng bắt đầu bằng +, -, # hay chỉ có dấu =. */
    private static final class CongThucNhieuDong extends AbstractBlockParser {

        private final Block khoi = new CustomBlock() { };
        private final SourceLines chu;
        private boolean dangMo;

        private CongThucNhieuDong(SourceLines doanTruoc) {
            chu = doanTruoc;
            dangMo = leMoc(doanTruoc.getContent());
        }

        private static BlockStart thu(ParserState state, MatchedBlockParser truoc) {
            String dong = state.getLine().getContent().toString();
            int dau = state.getNextNonSpaceIndex();
            if (state.getIndent() >= 4 || !dong.startsWith("$$", dau) || !leMoc(dong)) {
                return BlockStart.none();
            }
            SourceLines doanTruoc = truoc.getParagraphLines();
            BlockStart khoi = BlockStart.of(new CongThucNhieuDong(doanTruoc)).atIndex(dau);
            return doanTruoc.isEmpty() ? khoi : khoi.replaceParagraphLines(doanTruoc.getLines().size());
        }

        private static boolean leMoc(String s) {
            return (s.length() - s.replace("$$", "").length()) / 2 % 2 == 1;
        }

        @Override
        public Block getBlock() {
            return khoi;
        }

        @Override
        public BlockContinue tryContinue(ParserState state) {
            return dangMo && !state.isBlank()
                    ? BlockContinue.atIndex(state.getNextNonSpaceIndex()) : BlockContinue.none();
        }

        @Override
        public void addLine(SourceLine dong) {
            chu.addLine(dong);
            dangMo ^= leMoc(dong.getContent().toString());
        }

        @Override
        public void parseInlines(InlineParser trongDong) {
            Paragraph doan = new Paragraph();
            trongDong.parse(chu, doan);
            khoi.insertBefore(doan);
            khoi.unlink();
        }
    }
}
