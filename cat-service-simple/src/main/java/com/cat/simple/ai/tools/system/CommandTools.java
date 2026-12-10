package com.cat.simple.ai.tools.system;

import com.cat.simple.ai.config.AiProperties;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI 技能工作区命令执行工具。
 * <p>
 * 内置三道安全防线：
 * <ol>
 *   <li>总开关 {@code cat.ai.command-tool-enabled} 可随时在配置层关闭；</li>
 *   <li>高危命令黑名单 + Shell 元字符（{@code && / || / ; / | / > / < / `}）拦截；</li>
 *   <li>严格限制仅允许工作区 {@code cat.ai.workspace} 内的相对路径，禁止绝对路径与 {@code ..} 越界；</li>
 *   <li>60 秒超时强制终止与 10,000 字符输出截断。</li>
 * </ol>
 */
@Component
@RequiredArgsConstructor
public class CommandTools {

    private static final boolean IS_WINDOWS =
            System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");

    private static final long TIMEOUT_SECONDS = 60L;
    private static final int MAX_OUTPUT_CHARS = 10_000;

    private static final String[] DANGEROUS_PATTERNS = {
            "rm -rf", "sudo ", "curl ", "wget ", "shutdown", "reboot",
            "mkfs", "chmod 777", "ssh ", "nc ", "curl -x", ">/dev/",
            "format ", "del /f", "del /s", "rd /s", "reg delete", "reg add",
            "taskkill /f", "net user", "powershell -enc", "remove-item -recurse"
    };

    private static final String[] SHELL_METACHARACTERS = {"&&", "||", ";", "|", ">", "<", "`"};
    private static final Pattern CODE_PAGE_PATTERN = Pattern.compile("(\\d+)");

    private static volatile Charset cachedWindowsCharset;

    private final AiProperties aiProperties;

    /**
     * 在受限技能工作区内执行单条命令并返回标准输出/错误输出
     */
    @Tool("""
            Executes a command in the skill workspace and returns its output.
            Use this to run scripts bundled with the active skill.

            Rules for writing the command:
            - Use forward slashes in paths, e.g. 'java --version'
            - Use only RELATIVE paths inside the workspace; absolute paths
              (e.g. C:/Users/...) are rejected
            - Avoid shell-specific syntax: no quotes, pipes, or redirection
            - One command per call; if you need chained steps, call this tool multiple times
            - Each time this tool is invoked, it will revert to the default behavior of the workspace and will not remember the directory where it was last invoked.
            Constraints: 60-second timeout, output truncated to 10k chars.
            """)
    public String runCommand(
            @P("The command to execute with arguments, e.g. 'java --version'")
            String command) {
        if (!aiProperties.isCommandToolEnabled()) {
            return "Command rejected: command tool is disabled by server configuration";
        }
        if (!StringUtils.hasText(command)) {
            return "Command rejected: command must not be blank";
        }

        String normalizedCmd = command.trim();

        // 1. 危险命令黑名单
        String rejection = checkBlacklist(normalizedCmd);
        if (rejection != null) {
            return rejection;
        }

        // 2. 路径越界与 Shell 元字符检查
        Path root = Path.of(aiProperties.getWorkspace()).toAbsolutePath().normalize();
        rejection = checkPathEscape(normalizedCmd, root);
        if (rejection != null) {
            return rejection;
        }

        try {
            Files.createDirectories(root);
            ProcessBuilder pb = new ProcessBuilder(buildCommand(normalizedCmd));
            pb.directory(root.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();

            // 3. 先排空管道再 waitFor，防止子进程输出写满缓冲区导致死锁
            Charset outputCharset = getOutputCharset();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), outputCharset))) {
                char[] buf = new char[8192];
                int n;
                long limit = MAX_OUTPUT_CHARS * 2L;
                while ((n = reader.read(buf)) != -1 && sb.length() < limit) {
                    sb.append(buf, 0, n);
                }
            }

            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(2, TimeUnit.SECONDS);
                return "Command timed out after " + TIMEOUT_SECONDS + "s: " + normalizedCmd;
            }

            String output = sb.toString().trim();
            if (output.length() > MAX_OUTPUT_CHARS) {
                output = output.substring(0, MAX_OUTPUT_CHARS)
                        + "\n...[truncated, " + output.length() + " chars total]";
            }

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                return "Command failed (exit " + exitCode + "):\n" + output;
            }
            return output.isEmpty() ? "(no output)" : output;

        } catch (IOException e) {
            return "Failed to start command: " + e.getMessage()
                    + (IS_WINDOWS
                    ? "\n(hint: check if the program is in PATH, or that it exists in the workspace)"
                    : "");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Command execution was interrupted";
        }
    }

    String checkBlacklist(String cmd) {
        String lower = cmd.toLowerCase(Locale.ROOT);
        for (String danger : DANGEROUS_PATTERNS) {
            if (lower.contains(danger)) {
                return "Command rejected: contains forbidden pattern '" + danger + "'";
            }
        }
        return null;
    }

    String checkPathEscape(String cmd, Path root) {
        for (String bad : SHELL_METACHARACTERS) {
            if (cmd.contains(bad)) {
                return "Command rejected: shell metacharacter '" + bad
                        + "' is not allowed; split into multiple runCommand calls";
            }
        }

        for (String token : cmd.split("\\s+")) {
            if (token.isBlank()) {
                continue;
            }
            if (token.matches("(?i)[a-z]:.*") || token.startsWith("/") || token.startsWith("\\")) {
                return "Command rejected: absolute path not allowed, use relative: "
                        + token + " (workspace root: " + root + ")";
            }
            if (token.contains("/") || token.contains("\\") || "..".equals(token)) {
                Path resolved = root.resolve(token).normalize();
                if (!resolved.startsWith(root)) {
                    return "Command rejected: path escapes workspace: " + token;
                }
            }
        }
        return null;
    }

    private String[] buildCommand(String cmd) {
        if (IS_WINDOWS) {
            return new String[]{"cmd.exe", "/c", cmd};
        }
        return new String[]{"/bin/bash", "-c", cmd};
    }

    private Charset getOutputCharset() {
        if (!IS_WINDOWS) {
            return StandardCharsets.UTF_8;
        }
        if (cachedWindowsCharset == null) {
            synchronized (CommandTools.class) {
                if (cachedWindowsCharset == null) {
                    cachedWindowsCharset = detectWindowsConsoleCharset();
                }
            }
        }
        return cachedWindowsCharset;
    }

    private Charset detectWindowsConsoleCharset() {
        try {
            Process p = new ProcessBuilder("cmd.exe", "/c", "chcp").start();
            String chcpOut = new String(p.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
            Matcher matcher = CODE_PAGE_PATTERN.matcher(chcpOut);
            if (matcher.find()) {
                int cp = Integer.parseInt(matcher.group(1));
                if (cp == 65001) {
                    return StandardCharsets.UTF_8;
                }
                return Charset.forName("GBK");
            }
        } catch (Exception ignored) {
            // 回退至 GBK
        }
        return Charset.forName("GBK");
    }

}
