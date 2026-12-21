package com.reajason.javaweb.boot.mcp;

import com.reajason.javaweb.InvalidInputException;
import com.reajason.javaweb.boot.dto.MemShellGenerateRequest;
import com.reajason.javaweb.boot.dto.MemShellGenerateResponse;
import com.reajason.javaweb.boot.dto.ProbeShellGenerateRequest;
import com.reajason.javaweb.boot.dto.ProbeShellGenerateResponse;
import com.reajason.javaweb.boot.dto.RemoteOption;
import com.reajason.javaweb.boot.service.GenerationService;
import com.reajason.javaweb.boot.service.RemoteOptionsChannel;
import com.reajason.javaweb.boot.service.RemoteOptionsService;
import com.reajason.javaweb.memshell.MemShellGenerator;
import com.reajason.javaweb.memshell.MemShellResultExtensionRegistry;
import com.reajason.javaweb.memshell.PackerRegistry;
import com.reajason.javaweb.memshell.ToolConfigFactory;
import com.reajason.javaweb.memshell.config.ObfuscationScope;
import com.reajason.javaweb.memshell.obfuscation.OptionRegistry;
import com.reajason.javaweb.probe.ProbeContent;
import com.reajason.javaweb.probe.ProbeMethod;
import com.reajason.javaweb.probe.ProbeShellResultExtensionRegistry;
import com.reajason.javaweb.probe.generator.response.ResponseGenerator;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MCP tools that generate Java memory shells (内存马) and echo/probe shells (回显马)
 * for authorized security testing.
 *
 * @author ReaJason
 * @since 2026/9/30
 */
@Component
public class MemShellMcpTools {

    private final MemShellGenerator memShellGenerator;
    private final GenerationService generationService;
    private final RemoteOptionsService remoteOptionsService;

    public MemShellMcpTools(MemShellGenerator memShellGenerator, GenerationService generationService,
                            RemoteOptionsService remoteOptionsService) {
        this.memShellGenerator = memShellGenerator;
        this.generationService = generationService;
        this.remoteOptionsService = remoteOptionsService;
    }

    @McpTool(name = "memshell_capabilities", description = """
            List everything this server can generate: supported target servers mapped to their shell tools \
            and shell (injector) types, every shell tool's configurable parameters (name, type, enum options, \
            basic/advanced group), available payload packers, probe methods/contents and probe ResponseBody/ResponseHeader servers, \
            class obfuscation options (name, type, default value, valid range), memshell obfuscation scopes, \
            and optional bytecode result extensions (id, label, description, defaultEnabled) for memshell and probe results. \
            For fields whose ui.kind is remote-select, call list_remote_options with their tool and field name to \
            obtain valid option identifiers. Always call this first to discover valid values before calling \
            generate_memshell or generate_probe_shell.""")
    public Map<String, Object> capabilities() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("servers", memShellGenerator.getShellTypeCatalog().asMap());
        result.put("shellToolConfigs", ToolConfigFactory.describeAll());
        result.put("packers", PackerRegistry.getInstance().getTree());
        result.put("probeMethods", Arrays.stream(ProbeMethod.values()).map(Enum::name).toList());
        result.put("probeContents", Arrays.stream(ProbeContent.values()).map(Enum::name).toList());
        result.put("probeResponseServers", ResponseGenerator.getSupportedServers());
        result.put("obfuscationOptions", OptionRegistry.describeAll());
        result.put("obfuscationScopes", Arrays.stream(ObfuscationScope.values()).map(Enum::name).toList());
        result.put("memShellResultExtensions", MemShellResultExtensionRegistry.getInstance().listDescriptors());
        result.put("probeResultExtensions", ProbeShellResultExtensionRegistry.getInstance().listDescriptors());
        return result;
    }

    @McpTool(name = "list_remote_options", description = """
            List the display labels and stable identifiers for a shell-tool field whose ui.kind is remote-select in \
            memshell_capabilities. The remote URL is fixed by server configuration; callers cannot supply it. \
            Pass shellTool and field exactly as listed in shellToolConfigs. Use an option's value as the corresponding \
            shellToolConfig value in generate_memshell. For object fields, the server resolves that identifier to the \
            complete object using the current MCP credential; the complete remote object is not returned here.""")
    public Map<String, List<RemoteOption>> listRemoteOptions(
            @McpToolParam(description = "Shell tool name from memshell_capabilities") String shellTool,
            @McpToolParam(description = "Remote-select config field name") String field) {
        return Map.of("options", remoteOptionsService.listOptions(shellTool, field, RemoteOptionsChannel.MCP));
    }

    @McpTool(name = "generate_memshell", description = """
            Generate a Java memory shell (内存马): a fileless webshell injected into a running Java web server, for \
            authorized penetration testing. The shell is generated in this server and the complete payload is returned \
            in the tool result; no follow-up HTTP request is needed. \
            The request argument has the same JSON shape as the REST API POST /api/memshell/generate: \
            {"shellConfig": {"server": "Tomcat", "shellTool": "Godzilla", "shellType": "Filter", "targetJreVersion": 50, \
            "shrink": true, "debug": false}, "injectorConfig": {"urlPattern": "/*"}, "shellToolConfig": {...}, "packer": "DefaultBase64"}. \
            server/shellTool/shellType must come from memshell_capabilities (e.g. server=Tomcat, shellTool=Godzilla, shellType=Filter). \
            shellToolConfig keys are the config field names listed under shellToolConfigs in memshell_capabilities: \
            Godzilla/GodzillaSession -> pass + key; Behinder/AntSword -> pass; Command -> paramName (plus optional template with a {command} \
            placeholder, encryptor, implementationClass); Suo5/NeoreGeorg/Proxy -> optional headerName + headerValue; \
            Custom -> shellClassBase64. A key the chosen shellTool does not support is rejected. \
            For a remote-select object field, pass the string value returned by list_remote_options; passing a complete \
            inline object remains supported. All blank optional fields fall back to secure random defaults. \
            shellConfig.obfuscation enables class obfuscation (disabled by default): {"enabled": true} enables class \
            obfuscation, and obfuscation.options overrides individual settings — valid option keys, \
            defaults and ranges are listed as obfuscationOptions in memshell_capabilities; unknown keys are rejected. \
            SpEL-based packers automatically disable obfuscation to respect the 10000-character expression limit; \
            SpringGzipJDK17 packers enforce org.springframework.expression as the injector package. \
            shellConfig.obfuscationScope selects ALL (default: shell, complete injector group, helper and response wrapper), \
            MEMSHELL_INJECTOR (shell and complete injector group), INJECTOR (complete injector group only), \
            or MEMSHELL (main shell only). \
            shellConfig.bytecodeExtensions is an optional map of result extension id -> boolean (false unless set). \
            Extension ids must come from memShellResultExtensions in memshell_capabilities; unknown ids are rejected. \
            Enabled extensions run in ascending order after the result is assembled and may modify shell/injector/helper \
            bytecode and inner classes; derived size/base64 fields are refreshed automatically. \
            packer picks the payload format: use a name listed under packers in memshell_capabilities \
            (a category's children are the concrete variants; e.g. DefaultBase64, JSP, ScriptEngine, JavaDeserialize). \
            Leave it blank to produce the raw injector Base64 without any packer. \
            Returns {"memShellResult": {...}, "packResult": "<payload>"}. packResult is the final payload in the selected \
            packer format; memShellResult contains the shell/injector/helper class names, sizes, base64 class bytes and \
            the resolved configs.""")
    public MemShellGenerateResponse generateMemShell(
            @McpToolParam(description = "Generation request; same JSON shape as POST /api/memshell/generate")
            MemShellGenerateRequest request) {
        if (request == null) {
            throw new InvalidInputException("request is required");
        }
        return generationService.generateMemShell(request, RemoteOptionsChannel.MCP);
    }

    @McpTool(name = "generate_probe_shell", description = """
            Generate an echo/probe shell (回显马): a minimal in-memory shell used to \
            verify that memory-shell injection works on a target before deploying a full webshell, for authorized \
            penetration testing. The shell is generated in this server and the complete payload is returned in the \
            tool result; no follow-up HTTP request is needed. \
            The request argument has the same JSON shape as the REST API POST /api/probe/generate: \
            {"probeConfig": {"probeMethod": "ResponseBody", "probeContent": "Command", "targetJreVersion": 50}, \
            "probeContentConfig": {...}, "packer": "DefaultBase64"}. \
            probeMethod picks the verification channel: DNSLog -> out-of-band DNS callback, probeContentConfig needs \
            {"host": "xxx.dnslog.cn"}; Sleep -> time-based detection, needs ordered rules \
            {"sleepRules": [{"server": "Tomcat", "sleepSeconds": 5}, {"server": "Jetty", "sleepSeconds": 10}]}. \
            The first contains match against the detected type sleeps and then stops, so "Tomcat" also hits \
            "SpringWebMvc,Tomcat" and delays never accumulate; legacy {"seconds": 5, "sleepServer": "Tomcat"} remains accepted; \
            ResponseBody -> echo data in the HTTP response body, needs {"server": "Tomcat", "reqParamName": "cmd", \
            "commandTemplate": "optional template with a {command} placeholder"}; ResponseHeader -> echo data in HTTP \
            response headers only (strictly no body fallback), needs {"server": "Tomcat", "reqParamName": "cmd", \
            "respHeaderName": "X-Result"} (valid servers are listed as probeResponseServers in memshell_capabilities; \
            use server "Unknown" when the middleware is not known yet — it locates request/response objects via a \
            generic field-graph scan and identifies the current request by reqParamName, so requests must carry it \
            as a request parameter or a request header of the same name; \
            respHeaderName defaults to a random X- prefixed name; results up to 1500 chars \
            that are header-safe ASCII are plain text (CR/LF normalize to spaces), otherwise results are Base64 \
            and split across <name>, <name>-2, ... with <name>-E: b64 and <name>-C: chunkCount (<name>-T: 1 when \
            truncated to 4 chunks). \
            probeContent selects what to echo: ResponseBody/ResponseHeader support Server (echoes the detected \
            middleware type, e.g. "SpringWebMvc,Tomcat"; needs no reqParamName unless server is "Unknown"), Command, Bytecode, ScriptEngine \
            and Filter; DNSLog supports JDK and Server; Sleep supports Server. \
            probeConfig.obfuscation enables class obfuscation (disabled by default), same structure as generate_memshell. \
            SpEL-based packers automatically disable obfuscation to respect the 10000-character expression limit; \
            SpringGzipJDK17 packers enforce org.springframework.expression as the probe class package. \
            probeConfig.bytecodeExtensions is an optional map of result extension id -> boolean (false unless set). \
            Extension ids must come from probeResultExtensions in memshell_capabilities; unknown ids are rejected. \
            Enabled extensions run in ascending order after the probe result is assembled and may modify the shell bytecode; \
            derived size/base64 fields are refreshed automatically. \
            Returns {"probeShellResult": {...}, "packResult": "<payload>"}. packResult is the final payload in the selected \
            packer format; probeShellResult contains the class name, size, base64 class bytes and the resolved configs.""")
    public ProbeShellGenerateResponse generateProbeShell(
            @McpToolParam(description = "Generation request; same JSON shape as POST /api/probe/generate")
            ProbeShellGenerateRequest request) {
        if (request == null) {
            throw new InvalidInputException("request is required");
        }
        return generationService.generateProbeShell(request);
    }
}
