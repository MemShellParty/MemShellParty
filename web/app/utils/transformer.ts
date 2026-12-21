import type {
  InjectorConfig,
  ObfuscationConfig,
  ResultExtensionDescriptor,
  ShellConfig,
  ShellToolConfig,
  ShellToolConfigEntry,
} from "@/types/memshell";
import type { ProbeConfig, ProbeContentConfig } from "@/types/probeshell";
import type { MemShellFormSchema, ProbeShellFormSchema } from "@/types/schema";

import { usesRequestParam } from "@/lib/probe-config";

/**
 * 混淆选项：key=value 多行文本 → options 对象（与桌面端 OptionRegistry.parseFromText 同格式）。
 * 空行与 #、// 注释忽略；值保持字符串，由后端 OptionRegistry 统一做类型与范围校验。
 */
export function buildObfuscation(enabled?: boolean, optionsText?: string): ObfuscationConfig {
  if (!enabled) {
    return { enabled: false };
  }
  const text = optionsText?.trim();
  if (!text) {
    return { enabled: true, options: {} };
  }
  const options: Record<string, string> = {};
  for (const line of text.split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith("#") || trimmed.startsWith("//")) {
      continue;
    }
    const eq = trimmed.indexOf("=");
    if (eq <= 0) {
      throw new Error(`Invalid obfuscation option line (expected key=value): ${trimmed}`);
    }
    options[trimmed.slice(0, eq).trim()] = trimmed.slice(eq + 1).trim();
  }
  return { enabled: true, options };
}

/**
 * 按扩展目录归一化勾选状态：补齐默认值并丢弃当前目录中不存在的扩展 id，
 * 避免插件卸载后历史记录里的旧 id 触发后端 unknown extension 校验失败。
 */
export function normalizeBytecodeExtensions(
  current: Record<string, boolean> | undefined,
  descriptors?: Array<ResultExtensionDescriptor>,
): Record<string, boolean> {
  if (!descriptors) {
    return current ? { ...current } : {};
  }
  const normalized: Record<string, boolean> = {};
  for (const descriptor of descriptors) {
    const selected = current?.[descriptor.id];
    normalized[descriptor.id] =
      typeof selected === "boolean" ? selected : descriptor.defaultEnabled;
  }
  return normalized;
}

export function restoreMemShellFormValues(formValue: MemShellFormSchema): MemShellFormSchema {
  return {
    ...formValue,
    obfuscationScope: formValue.obfuscationScope ?? "ALL",
  };
}

function currentShellToolParams(
  formValue: MemShellFormSchema,
  shellToolConfigs?: Array<ShellToolConfigEntry>,
) {
  return shellToolConfigs?.find((config) => config.tool === formValue.shellTool)?.params;
}

function isObjectValue(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function missingRequiredRemoteFields(
  formValue: MemShellFormSchema,
  shellToolConfigs?: Array<ShellToolConfigEntry>,
): string[] {
  const values = formValue as Record<string, unknown>;
  return (currentShellToolParams(formValue, shellToolConfigs) ?? [])
    .filter((param) => param.ui?.kind === "remote-select" && param.ui.required)
    .filter((param) => {
      const value = values[param.name];
      return value === undefined || value === null || (typeof value === "string" && !value.trim());
    })
    .map((param) => param.name);
}

/** Remote values are generation-time inputs, not reusable per-user history state. */
export function sanitizeMemShellHistoryValues(
  formValue: MemShellFormSchema,
  shellToolConfigs?: Array<ShellToolConfigEntry>,
): MemShellFormSchema {
  const ordinaryCurrentNames = new Set(
    (currentShellToolParams(formValue, shellToolConfigs) ?? [])
      .filter((param) => param.ui?.kind !== "remote-select")
      .map((param) => param.name),
  );
  const remoteNames = (shellToolConfigs ?? []).flatMap((config) =>
    config.params.filter((param) => param.ui?.kind === "remote-select").map((param) => param.name),
  );
  if (remoteNames.length === 0) return formValue;
  const sanitized = { ...formValue } as Record<string, unknown>;
  for (const name of remoteNames) {
    if (!ordinaryCurrentNames.has(name)) delete sanitized[name];
  }
  return sanitized as MemShellFormSchema;
}

export function transformToPostData(
  formValue: MemShellFormSchema,
  shellToolConfigs?: Array<ShellToolConfigEntry>,
  resultExtensions?: Array<ResultExtensionDescriptor>,
) {
  const shellConfig: ShellConfig = {
    server: formValue.server,
    serverVersion: formValue.serverVersion,
    shellTool: formValue.shellTool,
    shellType: formValue.shellType,
    debug: formValue.debug,
    targetJreVersion: formValue.targetJdkVersion,
    byPassJavaModule: formValue.byPassJavaModule,
    shrink: formValue.shrink,
    lambdaSuffix: formValue.lambdaSuffix,
    probe: formValue.probe
      ? {
          probeMethod: formValue.probeMethod || "ResponseBody",
          probeContent: "Bytecode",
          respHeaderName:
            formValue.probeMethod === "ResponseHeader" ? formValue.respHeaderName : undefined,
        }
      : undefined,
    obfuscation: buildObfuscation(formValue.obfuscation, formValue.obfuscationOptions),
    obfuscationScope: formValue.obfuscationScope ?? "ALL",
    bytecodeExtensions: normalizeBytecodeExtensions(formValue.bytecodeExtensions, resultExtensions),
  };
  // Only the current shell tool's own params (per the config catalog) plus shellClassName may be
  // sent: values left over from another tool are rejected by the backend.
  const shellToolConfig: ShellToolConfig = {
    shellClassName: formValue.shellClassName,
  };
  const shellToolParams = currentShellToolParams(formValue, shellToolConfigs);
  for (const param of shellToolParams ?? []) {
    const value = formValue[param.name as keyof MemShellFormSchema] as unknown;
    if (param.type === "object") {
      if (value === undefined || value === null || value === "") continue;
      if (isObjectValue(value)) {
        shellToolConfig[param.name] = value;
      } else if (param.ui?.kind === "remote-select" && typeof value === "string") {
        shellToolConfig[param.name] = value;
      } else {
        throw new TypeError(`Shell tool object parameter must be a JSON object: ${param.name}`);
      }
    } else if (typeof value === "string" && value !== "") {
      shellToolConfig[param.name] = value;
    }
  }

  const injectorConfig: InjectorConfig = {
    urlPattern: formValue.urlPattern,
    // SpringGzipJDK17 系打包方式的 org.springframework.expression 类名由服务端用词表补齐，
    // 这里不再生成随机大小写字母
    injectorClassName: formValue.injectorClassName,
    staticInitialize: formValue.staticInitialize,
  };
  return {
    shellConfig,
    shellToolConfig,
    injectorConfig,
    packer: formValue.packingMethod,
  };
}

export function normalizeProbeFormValues(formValue: ProbeShellFormSchema): ProbeShellFormSchema {
  if (formValue.sleepRules?.length) {
    return {
      ...formValue,
      sleepRules: formValue.sleepRules.map((rule) => ({ ...rule })),
      sleepServer: undefined,
      seconds: undefined,
    };
  }
  const legacySeconds = formValue.seconds;
  return {
    ...formValue,
    sleepRules: [
      {
        server: formValue.sleepServer?.trim() || "Tomcat",
        sleepSeconds:
          legacySeconds !== undefined && Number.isInteger(legacySeconds) && legacySeconds > 0
            ? legacySeconds
            : 5,
      },
    ],
    sleepServer: undefined,
    seconds: undefined,
  };
}

export function transformToProbePostData(
  formValue: ProbeShellFormSchema,
  resultExtensions?: Array<ResultExtensionDescriptor>,
) {
  const probeConfig: ProbeConfig = {
    probeMethod: formValue.probeMethod,
    probeContent: formValue.probeContent,
    shellClassName: formValue.shellClassName,
    shrink: formValue.shrink,
    debug: formValue.debug,
    byPassJavaModule: formValue.byPassJavaModule,
    staticInitialize: formValue.staticInitialize,
    lambdaSuffix: formValue.lambdaSuffix,
    obfuscation: buildObfuscation(formValue.obfuscation, formValue.obfuscationOptions),
    bytecodeExtensions: normalizeBytecodeExtensions(formValue.bytecodeExtensions, resultExtensions),
  };
  const probeContentConfig: ProbeContentConfig = {
    host: formValue.host,
    server: formValue.server,
    reqParamName: usesRequestParam(formValue.probeContent, formValue.server)
      ? formValue.reqParamName
      : undefined,
    commandTemplate: formValue.commandTemplate,
    respHeaderName: formValue.respHeaderName,
  };
  if (formValue.probeMethod === "Sleep") {
    probeContentConfig.sleepRules = formValue.sleepRules ?? [];
  }

  return {
    probeConfig,
    probeContentConfig,
    packer: formValue.packingMethod,
  };
}

/**
 * Generates a URL with the current form values as query parameters
 * @param values The form values
 * @returns A URL string with query parameters
 */
export function generateShareableUrl(values: MemShellFormSchema): string {
  const params = new URLSearchParams();

  // Helper function to add parameters only if they have non-default values
  const addParam = (key: string, value: unknown, defaultValue: unknown) => {
    if (value !== defaultValue) {
      params.append(key, String(value));
    }
  };

  // Add all form values to the URL parameters
  addParam("server", values.server, "Tomcat");
  addParam("targetJdkVersion", values.targetJdkVersion, "50");
  addParam("debug", values.debug, false);
  addParam("byPassJavaModule", values.byPassJavaModule, false);
  addParam("shellClassName", values.shellClassName, "");
  addParam("shellTool", values.shellTool, "");
  addParam("shellType", values.shellType, "Listener");
  addParam("urlPattern", values.urlPattern, "/*");
  addParam("pass", values.pass, "pass");
  addParam("key", values.key, "key");
  addParam("paramName", values.paramName, "cmd");
  addParam("headerName", values.headerName, "User-Agent");
  addParam("headerValue", values.headerValue, "test");
  addParam("injectorClassName", values.injectorClassName, "");
  addParam("packingMethod", values.packingMethod, "DefaultBase64");
  addParam("shrink", values.shrink, false);
  addParam("shellClassBase64", values.shellClassBase64, "");

  // Return the current URL with the query parameters
  return `${window.location.origin}${window.location.pathname}?${params.toString()}`;
}
