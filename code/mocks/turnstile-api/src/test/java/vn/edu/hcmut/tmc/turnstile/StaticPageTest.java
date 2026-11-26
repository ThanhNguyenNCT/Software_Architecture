package vn.edu.hcmut.tmc.turnstile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import vn.edu.hcmut.tmc.turnstile.support.TestBeans;

/**
 * Trang cổng tĩnh: fragment {@code docs/design/gates/gate-b.html} và {@code docs/design/tokens.css} được chép
 * nguyên văn (Docker build context là thư mục mock nên không đọc được {@code docs/}). Test so với bản gốc để
 * bản chép không lệch khi bản gốc đổi.
 */
@SpringBootTest
@Import(TestBeans.class)
class StaticPageTest {

    @Autowired
    WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    static String norm(String s) {
        return s.replace("\r\n", "\n");
    }

    /** File trong repo; Maven chạy trong code/mocks/turnstile-api nên gốc repo là ../../.. */
    static String repo(String p) throws IOException {
        return norm(Files.readString(Path.of("../../..", p)));
    }

    String fetch(String path) throws Exception {
        return norm(mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(UTF_8));
    }

    @Test
    void rootForwardsToIndex() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
    }

    @Test
    void indexEmbedsGateFragmentVerbatimBeforeScripts() throws Exception {
        String html = fetch("/index.html");
        String fragment = repo("docs/design/gates/gate-b.html").strip();
        assertThat(html).contains(fragment).contains(".gb .gb-controls{display:none}").contains("href=\"tokens.css\"");
        assertThat(html.indexOf(fragment)).isLessThan(html.indexOf("src=\"gate-page.js\""));
        assertThat(html.indexOf("src=\"gate-page.js\"")).isLessThan(html.indexOf("src=\"panel.js\""));
    }

    @Test
    void tokensCopiedVerbatim() throws Exception {
        String css = fetch("/tokens.css");
        assertThat(css).startsWith("/* Bản chép của docs/design/tokens.css");
        assertThat(css).endsWith(repo("docs/design/tokens.css"));
    }

    @Test
    void scriptsNeverUseInnerHtml() throws Exception {
        assertThat(fetch("/gate-page.js")).doesNotContain("innerHTML");
        assertThat(fetch("/panel.js")).doesNotContain("innerHTML");
    }
}
