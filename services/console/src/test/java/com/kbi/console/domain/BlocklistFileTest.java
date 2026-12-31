package com.kbi.console.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** What a blocklist file may hold (PRD-004 FR-023). */
class BlocklistFileTest {
  private static List<String> read(String content) {
    return BlocklistFile.numbers(content.getBytes(StandardCharsets.UTF_8));
  }

  private static String numbers(int count) {
    return IntStream.range(0, count)
        .mapToObj(number -> String.format("%012d", number))
        .collect(Collectors.joining("\n"));
  }

  @Test
  void takesOneNumberEachLineWithAnyLineEndAndByteOrderMark() {
    assertThat(read("\uFEFF079000000001\r\n\r\n 079000000002 \n079000000003"))
        .containsExactly("079000000001", "079000000002", "079000000003");
    assertThat(read("")).isEmpty();
  }

  @Test
  void namesTheFirstLineThatIsNotNumber() {
    for (String wrong : new String[] {"07900000000", "0790000000012", "07900000000A", "1;2"}) {
      assertThatThrownBy(() -> read("079000000001\n\n" + wrong))
          .isInstanceOfSatisfying(
              UnreadableListException.class, refused -> assertThat(refused.line()).isEqualTo(3))
          .hasMessage("the list cannot be read at line 3");
    }
  }

  @Test
  void holdsAtMost50000Numbers() {
    assertThat(read(numbers(BlocklistFile.MOST))).hasSize(50_000);
    assertThatThrownBy(() -> read(numbers(BlocklistFile.MOST + 1)))
        .isInstanceOfSatisfying(
            UnreadableListException.class, refused -> assertThat(refused.line()).isZero());
  }
}
