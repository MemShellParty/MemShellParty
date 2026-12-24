import type { TFunction } from "i18next";
import type { FieldErrors, ResolverResult } from "react-hook-form";

import { useCallback } from "react";
import * as yup from "yup";

import { type ObfuscationScope, ShellToolType } from "./memshell";

export const memShellFormSchema = yup.object({
  server: yup.string().required().min(1),
  serverVersion: yup.string().required().min(1),
  targetJdkVersion: yup.string().optional(),
  debug: yup.boolean().optional(),
  byPassJavaModule: yup.boolean().optional(),
  staticInitialize: yup.boolean().optional(),
  shellClassName: yup.string().optional(),
  shellTool: yup.string().required().min(1),
  shellType: yup.string().required().min(1),
  urlPattern: yup.string().optional(),
  pass: yup.string().optional(),
  key: yup.string().optional(),
  paramName: yup.string().optional(),
  template: yup.string().optional(),
  implementationClass: yup.string().optional(),
  headerName: yup.string().optional(),
  headerValue: yup.string().optional(),
  injectorClassName: yup.string().optional(),
  packingMethod: yup.string().required().min(1),
  shrink: yup.boolean().optional(),
  lambdaSuffix: yup.boolean().optional(),
  probe: yup.boolean().optional(),
  probeMethod: yup.string().optional(),
  respHeaderName: yup.string().optional(),
  obfuscation: yup.boolean().optional(),
  obfuscationOptions: yup.string().optional(),
  obfuscationScope: yup
    .mixed<ObfuscationScope>()
    .oneOf(["ALL", "MEMSHELL_INJECTOR", "INJECTOR", "MEMSHELL"])
    .optional(),
  shellClassBase64: yup.string().optional(),
  encryptor: yup.string().optional(),
  bytecodeExtensions: yup.mixed<Record<string, boolean>>().optional(),
});

type ValidationResult = ResolverResult<MemShellFormSchema>;

const urlPatternIsNeeded = (shellType: string) => {
  if (shellType.startsWith("Agent")) {
    return false;
  }
  return (
    shellType.endsWith("Servlet") ||
    shellType.endsWith("ControllerHandler") ||
    shellType === "HandlerMethod" ||
    shellType === "HandlerFunction" ||
    // RawWebSocket 依附 Filter 注入，URL 规则与 Filter 一致，默认 /* 合法
    (shellType.endsWith("WebSocket") && !shellType.endsWith("RawWebSocket"))
  );
};

const isInvalidUrl = (urlPattern: string | undefined) =>
  urlPattern === "/" || urlPattern === "/*" || !urlPattern?.startsWith("/") || !urlPattern;

export const useYupValidationResolver = (validationSchema: yup.AnySchema, t: TFunction) =>
  useCallback(
    async (data: MemShellFormSchema, _context: any): Promise<ValidationResult> => {
      try {
        const values = (await validationSchema.validate(data, {
          abortEarly: false,
        })) as MemShellFormSchema;

        const urlPattern: keyof MemShellFormSchema = "urlPattern";
        const shellClassBase64: keyof MemShellFormSchema = "shellClassBase64";
        const serverVersion: keyof MemShellFormSchema = "serverVersion";
        const respHeaderName: keyof MemShellFormSchema = "respHeaderName";
        const errors = {} as any;

        if (urlPatternIsNeeded(values?.shellType) && isInvalidUrl(values?.urlPattern)) {
          errors[urlPattern] = {
            type: "custom",
            message: t("memshell:tips.specificUrlPattern"),
          };
        }
        if (values.shellTool === ShellToolType.Custom && !values.shellClassBase64) {
          errors[shellClassBase64] = {
            type: "custom",
            message: t("memshell:tips.customShellClass"),
          };
        }
        const headerName = values.respHeaderName?.trim();
        if (
          values.probe &&
          values.probeMethod === "ResponseHeader" &&
          headerName &&
          !/^[!#$%&'*+.^_`|~0-9A-Za-z-]+$/.test(headerName)
        ) {
          errors[respHeaderName] = {
            type: "custom",
            message: t("memshell:tips.responseHeader.name.invalid"),
          };
        }
        if (
          values.server === "TongWeb" &&
          values.shellType === "Valve" &&
          values.serverVersion === "Unknown"
        ) {
          errors[serverVersion] = {
            type: "custom",
            message: t("memshell:tips.serverVersion"),
          };
        }

        if (
          values.server === "Jetty" &&
          (values.shellType === "Handler" || values.shellType === "JakartaHandler") &&
          values.serverVersion === "Unknown"
        ) {
          errors[serverVersion] = {
            type: "custom",
            message: t("memshell:tips.serverVersion"),
          };
        }

        return {
          values,
          errors,
        };
      } catch (errors) {
        if (errors instanceof yup.ValidationError) {
          return {
            values: {},
            errors: errors.inner.reduce(
              (allErrors, currentError) => {
                (allErrors as Record<string, unknown>)[currentError.path || "server"] = {
                  type: currentError.type ?? "validation",
                  message: currentError.message,
                };
                return allErrors;
              },
              {} as Record<string, unknown>,
            ) as FieldErrors<MemShellFormSchema>,
          };
        }

        return {
          values: {},
          errors: {
            server: {
              type: "unknown",
              message: "An unexpected validation error occurred",
            },
          },
        };
      }
    },
    [validationSchema, t],
  );

export type MemShellFormSchema = yup.InferType<typeof memShellFormSchema>;

export type ProbeShellFormSchema = yup.InferType<typeof probeShellFormSchema>;

const sleepRuleSchema = yup.object({
  server: yup.string().trim().required("tips.sleepRules.server.required"),
  sleepSeconds: yup
    .number()
    .typeError("tips.sleepRules.seconds.positive")
    .integer("tips.sleepRules.seconds.positive")
    .moreThan(0, "tips.sleepRules.seconds.positive")
    .required("tips.sleepRules.seconds.positive"),
});

export const probeShellFormSchema = yup.object().shape({
  probeMethod: yup.string().required(),
  probeContent: yup.string().required(),
  shellClassName: yup.string().optional(),
  host: yup.string().optional(),
  server: yup.string().optional(),
  reqParamName: yup.string().optional(),
  commandTemplate: yup.string().optional(),
  respHeaderName: yup.string().optional(),
  seconds: yup.number().optional(),
  sleepServer: yup.string().optional(),
  sleepRules: yup
    .array()
    .of(sleepRuleSchema)
    .min(1, "tips.sleepRules.required")
    .required("tips.sleepRules.required")
    .test("unique-sleep-servers", function (rules) {
      if (!rules) return true;
      const seen = new Set<string>();
      for (let index = 0; index < rules.length; index++) {
        const server = rules[index]?.server;
        if (!server) continue;
        if (seen.has(server)) {
          return this.createError({
            path: `sleepRules[${index}].server`,
            message: "tips.sleepRules.server.duplicate",
          });
        }
        seen.add(server);
      }
      return true;
    }),
  packingMethod: yup.string().required(),
  targetJdkVersion: yup.string().optional(),
  debug: yup.boolean().optional(),
  byPassJavaModule: yup.boolean().optional(),
  shrink: yup.boolean().optional(),
  staticInitialize: yup.boolean().optional(),
  lambdaSuffix: yup.boolean().optional(),
  obfuscation: yup.boolean().optional(),
  obfuscationOptions: yup.string().optional(),
  bytecodeExtensions: yup.mixed<Record<string, boolean>>().optional(),
});

type ProbeValidationResult = ResolverResult<ProbeShellFormSchema>;

function assignProbeFieldError(errors: Record<string, any>, path: string, error: unknown) {
  // Yup uses sleepRules[0].server while React Hook Form also accepts dotted indexes.
  // Build nested error objects instead of exposing the whole path as one flat property.
  const normalizedPath = path === "sleepRules" ? "sleepRules.root" : path;
  const segments = normalizedPath.replace(/\[(\d+)\]/g, ".$1").split(".");
  let target = errors;
  for (let index = 0; index < segments.length - 1; index++) {
    const segment = segments[index];
    target[segment] ??= /^\d+$/.test(segments[index + 1]) ? [] : {};
    target = target[segment];
  }
  target[segments[segments.length - 1]] = error;
}

export const useYupValidationProbeResolver = (validationSchema: yup.AnySchema, t: TFunction) =>
  useCallback(
    async (data: ProbeShellFormSchema, _context: any): Promise<ProbeValidationResult> => {
      try {
        const values = (await validationSchema.validate(data, {
          abortEarly: false,
        })) as ProbeShellFormSchema;

        const host: keyof ProbeShellFormSchema = "host";
        const server: keyof ProbeShellFormSchema = "server";
        const respHeaderName: keyof ProbeShellFormSchema = "respHeaderName";
        const errors = {} as any;

        if (values.probeMethod === "DNSLog" && !values.host) {
          errors[host] = {
            type: "custom",
            message: t("probeshell:tips.dnslog.host.required"),
          };
        }
        if (
          (values.probeMethod === "ResponseBody" || values.probeMethod === "ResponseHeader") &&
          !values.server
        ) {
          errors[server] = {
            type: "custom",
            message: t("probeshell:tips.server.required"),
          };
        }
        const headerName = values.respHeaderName?.trim();
        if (
          values.probeMethod === "ResponseHeader" &&
          headerName &&
          !/^[!#$%&'*+.^_`|~0-9A-Za-z-]+$/.test(headerName)
        ) {
          errors[respHeaderName] = {
            type: "custom",
            message: t("probeshell:tips.responseHeader.name.invalid"),
          };
        }
        return {
          values,
          errors,
        };
      } catch (errors) {
        if (errors instanceof yup.ValidationError) {
          return {
            values: {},
            errors: errors.inner.reduce((allErrors, currentError) => {
              const path = currentError.path || "server";
              const message = path.startsWith("sleepRules")
                ? t(`probeshell:${currentError.message}`)
                : currentError.message;
              assignProbeFieldError(allErrors as Record<string, any>, path, {
                type: currentError.type ?? "validation",
                message,
              });
              return allErrors;
            }, {} as FieldErrors<ProbeShellFormSchema>),
          };
        }

        return {
          values: {},
          errors: {
            server: {
              type: "unknown",
              message: "An unexpected validation error occurred",
            },
          },
        };
      }
    },
    [validationSchema, t],
  );
