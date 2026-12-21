import type { ObfuscationConfig, ObfuscationInfo } from "./memshell";

export type ProbeMethod = "ResponseBody" | "ResponseHeader" | "DNSLog" | "Sleep";

export type ProbeContent =
  | "BasicInfo"
  | "Server"
  | "OS"
  | "JDK"
  | "Bytecode"
  | "Command"
  | "ScriptEngine"
  | "Filter";

export interface ProbeConfig {
  probeMethod: string;
  probeContent: string;
  respHeaderName?: string;
  shellClassName?: string;
  targetJreVersion?: string;
  debug?: boolean;
  byPassJavaModule?: boolean;
  shrink?: boolean;
  staticInitialize?: boolean;
  lambdaSuffix?: boolean;
  obfuscation?: ObfuscationConfig;
  bytecodeExtensions?: Record<string, boolean>;
}

export interface SleepRule {
  server: string;
  sleepSeconds: number;
}

export interface ProbeContentConfig {
  host?: string;
  seconds?: number;
  sleepServer?: string;
  sleepRules?: SleepRule[];
  server?: string;
  reqParamName?: string;
  commandTemplate?: string;
  respHeaderName?: string;
}

export interface DNSLogConfig {
  host: string;
}

export interface SleepConfig {
  /** New responses contain ordered rules; legacy history may only contain server + seconds. */
  sleepRules?: SleepRule[];
  server?: string;
  seconds?: number;
}

export interface ResponseConfig {
  server: string;
  reqParamName?: string;
  commandTemplate: string;
  respHeaderName?: string;
}

export interface PayloadFormValues {
  probeMethod: ProbeMethod;
  probeContent?: ProbeContent;
  debug?: boolean;
  byPassJavaModule?: boolean;
  shrink?: boolean;
  host?: string;
  server?: string;
  reqParamName?: string;
  commandTemplate?: string;
  respHeaderName?: string;
  sleepServer?: string;
  seconds?: number;
  sleepRules: SleepRule[];
  packingMethod: string;
}

export interface ProbeShellGenerateResponse {
  probeShellResult: ProbeShellResult;
  packResult?: string;
}

export interface ProbeShellResult {
  shellClassName: string;
  shellSize: number;
  shellBytesBase64Str: string;
  probeConfig: ProbeConfig;
  probeContentConfig: DNSLogConfig | ResponseConfig | SleepConfig;
  obfuscationInfo?: ObfuscationInfo;
}
