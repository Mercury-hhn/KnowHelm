package com.example.learning.modules.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextSplitterTest {

    @Test
    void splitRespectsSentenceBreaksAndLength() {
        String raw = "第一段内容很长，会在这里断句。第二段内容继续补充，包含多个句子。第三句依旧存在，用于测试切分效果。最后一句确保长度超过 200 字符。"
            + "为了凑字数，我们继续追加一些描述：这是一个测试文本，包含中文标点和空格。"
            + "在超过阈值时应优先在句号处分段，而不是直接截断中间。"
            + "测试结束。";

        List<String> chunks = TextSplitter.split(raw, 50, 140);

        assertThat(chunks).isNotEmpty();
        // 预期每段长度在阈值附近，并且保持完整句子结尾
        assertThat(chunks).allMatch(c -> c.length() >= 50 && c.length() <= 140);
        assertThat(chunks.get(0)).endsWith("。");
    }

    @Test
    void normalizeRemovesExtraWhitespace() {
        String raw = "  Hello \r\n World\t\t!  ";
        List<String> chunks = TextSplitter.split(raw, 3, 20);
        assertThat(chunks).containsExactly("Hello World !");
    }
}
