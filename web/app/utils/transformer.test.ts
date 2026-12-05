import type { ShellToolConfigEntry } from "@/types/memshell";

import assert from "node:assert/strict";
import { test } from "node:test";

import {
  type MemShellFormSchema,
  memShellFormSchema,
  type ProbeShellFormSchema,
  probeShellFormSchema,
} from "@/types/schema";
import {
  generateShareableUrl,
  missingRequiredRemoteFields,
  normalizeProbeFormValues,
  restoreMemShellFormValues,
  sanitizeMemShellHistoryValues,
  transformToPostData,
  transformToProbePostData,
} from "@/utils/transformer";

function memShellValues(overrides: Record<string, unknown> = {}): MemShellFormSchema {
  return {
    server: "Tomcat",
    serverVersion: "Unknown",
    shellTool: "Godzilla",
    shellType: "Listener",
    packingMethod: "DefaultBase64",
    ...overrides,
  };
}

test("shareable URLs retain Godzilla even when it is not the configured first tool", () => {
  const previousWindow = Object.getOwnPropertyDescriptor(globalThis, "window");
  Object.defineProperty(globalThis, "window", {
    configurable: true,
    value: { location: { origin: "https://example.test", pathname: "/memshell" } },
  });
  try {
    const url = new URL(generateShareableUrl(memShellValues({ shellTool: "Godzilla" })));
    assert.equal(url.searchParams.get("shellTool"), "Godzilla");
  } finally {
    if (previousWindow) Object.defineProperty(globalThis, "window", previousWindow);
    else Reflect.deleteProperty(globalThis, "window");
  }
});

test("memshell transformation defaults a missing obfuscation scope to ALL", () => {
  const { shellConfig } = transformToPostData(memShellValues());

  assert.equal(shellConfig.obfuscationScope, "ALL");
  assert.deepEqual(shellConfig.obfuscation, { enabled: false });
});

test("memshell transformation keeps the selected scope beside obfuscation", () => {
  const { shellConfig } = transformToPostData(
    memShellValues({ obfuscation: true, obfuscationScope: "INJECTOR" }),
  );

  assert.equal(shellConfig.obfuscationScope, "INJECTOR");
  assert.deepEqual(shellConfig.obfuscation, { enabled: true, options: {} });
});

test("disabling obfuscation does not enable it through scope selection", () => {
  const { shellConfig } = transformToPostData(
    memShellValues({ obfuscation: false, obfuscationScope: "MEMSHELL" }),
  );

  assert.equal(shellConfig.obfuscationScope, "MEMSHELL");
  assert.deepEqual(shellConfig.obfuscation, { enabled: false });
});

test("history restore defaults only a missing scope and preserves existing values", () => {
  const historical = memShellValues({ shellClassName: "example.Shell" });
  const restored = restoreMemShellFormValues(historical);

  assert.equal(restored.obfuscationScope, "ALL");
  assert.equal(restored.shellClassName, "example.Shell");
  assert.equal(historical.obfuscationScope, undefined);

  assert.equal(
    restoreMemShellFormValues(memShellValues({ obfuscationScope: "MEMSHELL" })).obfuscationScope,
    "MEMSHELL",
  );
});

function remoteConfig(required = true): ShellToolConfigEntry[] {
  return [
    {
      tool: "Godzilla",
      params: [
        {
          name: "profile",
          type: "object",
          options: [],
          group: "BASIC",
          ui: {
            kind: "remote-select",
            urlQueryParam: "profileUrlParam",
            itemsPath: "",
            labelPath: "name",
            valuePath: "id",
            required,
          },
        },
      ],
    },
    {
      tool: "Behinder",
      params: [{ name: "unrelated", type: "string", options: [], group: "BASIC" }],
    },
  ];
}

test("memshell transformation preserves a remote object reference and filters other tools", () => {
  const { shellToolConfig } = transformToPostData(
    memShellValues({ profile: "profile-a", unrelated: "must-not-leak" }),
    remoteConfig(),
  );

  assert.equal(shellToolConfig.profile, "profile-a");
  assert.equal(shellToolConfig.unrelated, undefined);
});

test("memshell transformation still permits an inline remote object", () => {
  const profile = { id: "a", name: "Profile A", nested: { enabled: true } };
  const { shellToolConfig } = transformToPostData(
    memShellValues({ profile, unrelated: "must-not-leak" }),
    remoteConfig(),
  );

  assert.equal(shellToolConfig.profile, profile);
  assert.equal(shellToolConfig.unrelated, undefined);
});

test("the form schema retains dynamic remote object values", async () => {
  const profile = { id: "a", name: "Profile A" };
  const validated = await memShellFormSchema.validate(memShellValues({ profile }));
  assert.deepEqual((validated as Record<string, unknown>).profile, profile);
});

test("memshell transformation rejects scalars for ordinary object fields and arrays for remote fields", () => {
  const ordinaryObjectConfig = remoteConfig();
  delete ordinaryObjectConfig[0].params[0].ui;
  assert.throws(
    () => transformToPostData(memShellValues({ profile: "{}" }), ordinaryObjectConfig),
    /must be a JSON object: profile/,
  );
  assert.throws(
    () => transformToPostData(memShellValues({ profile: ["not", "an", "object"] }), remoteConfig()),
    /must be a JSON object: profile/,
  );
});

test("required remote fields fail validation only when no value is selected", () => {
  assert.deepEqual(missingRequiredRemoteFields(memShellValues(), remoteConfig()), ["profile"]);
  assert.deepEqual(
    missingRequiredRemoteFields(memShellValues({ profile: {} }), remoteConfig()),
    [],
  );
  assert.deepEqual(missingRequiredRemoteFields(memShellValues(), remoteConfig(false)), []);
});

test("history sanitizing removes remote values without mutating ordinary form state", () => {
  const values = memShellValues({ profile: { id: "a" }, pass: "ordinary-value" });
  const sanitized = sanitizeMemShellHistoryValues(values, remoteConfig());

  assert.equal((sanitized as Record<string, unknown>).profile, undefined);
  assert.equal(sanitized.pass, "ordinary-value");
  assert.deepEqual((values as Record<string, unknown>).profile, { id: "a" });
});

test("history sanitizing also removes remote values left on an inactive tool", () => {
  const inactiveRemote = remoteConfig()[1];
  const configs: ShellToolConfigEntry[] = [
    { tool: "Godzilla", params: [] },
    { ...inactiveRemote, params: [remoteConfig()[0].params[0]] },
  ];
  const sanitized = sanitizeMemShellHistoryValues(
    memShellValues({ profile: { id: "inactive" } }),
    configs,
  );
  assert.equal((sanitized as Record<string, unknown>).profile, undefined);
});

test("history sanitizing preserves a same-named ordinary field on the current tool", () => {
  const ordinary: ShellToolConfigEntry = {
    tool: "Godzilla",
    params: [{ name: "profile", type: "string", options: [], group: "BASIC" }],
  };
  const inactiveRemote = remoteConfig()[1];
  const configs = [ordinary, { ...inactiveRemote, params: [remoteConfig()[0].params[0]] }];
  const sanitized = sanitizeMemShellHistoryValues(
    memShellValues({ profile: "ordinary-current-value" }),
    configs,
  );
  assert.equal((sanitized as Record<string, unknown>).profile, "ordinary-current-value");
});

function probeValues(overrides: Record<string, unknown> = {}): ProbeShellFormSchema {
  return {
    probeMethod: "Sleep",
    probeContent: "Server",
    packingMethod: "DefaultBase64",
    sleepRules: [{ server: "Tomcat", sleepSeconds: 5 }],
    ...overrides,
  };
}

test("probe transformation submits ordered sleep rules without legacy fields", () => {
  const { probeContentConfig } = transformToProbePostData(
    probeValues({
      sleepRules: [
        { server: "Tomcat", sleepSeconds: 5 },
        { server: "Jetty", sleepSeconds: 10 },
        { server: "BES", sleepSeconds: 15 },
        { server: "TongWeb", sleepSeconds: 20 },
      ],
      sleepServer: "Tomcat",
      seconds: 5,
    }),
  );

  assert.deepEqual(probeContentConfig.sleepRules, [
    { server: "Tomcat", sleepSeconds: 5 },
    { server: "Jetty", sleepSeconds: 10 },
    { server: "BES", sleepSeconds: 15 },
    { server: "TongWeb", sleepSeconds: 20 },
  ]);
  assert.equal("sleepServer" in probeContentConfig, false);
  assert.equal("seconds" in probeContentConfig, false);
});

test("probe history restore migrates legacy values without mutating the record", () => {
  const historical = probeValues({ sleepRules: undefined, sleepServer: "Jetty", seconds: 10 });
  const restored = normalizeProbeFormValues(historical);

  assert.deepEqual(restored.sleepRules, [{ server: "Jetty", sleepSeconds: 10 }]);
  assert.equal(historical.sleepRules, undefined);
  assert.deepEqual(normalizeProbeFormValues(probeValues({ sleepRules: undefined })).sleepRules, [
    { server: "Tomcat", sleepSeconds: 5 },
  ]);
});

test("probe schema validates sleep rule presence, values and uniqueness", async () => {
  await probeShellFormSchema.validate(
    probeValues({
      sleepRules: [
        { server: "Tomcat", sleepSeconds: 5 },
        { server: "Jetty", sleepSeconds: 10 },
      ],
    }),
  );

  await assert.rejects(probeShellFormSchema.validate(probeValues({ sleepRules: [] })), {
    path: "sleepRules",
  });
  await assert.rejects(
    probeShellFormSchema.validate(
      probeValues({
        sleepRules: [
          { server: "Tomcat", sleepSeconds: 5 },
          { server: "Tomcat", sleepSeconds: 10 },
        ],
      }),
    ),
    { path: "sleepRules[1].server" },
  );
  await assert.rejects(
    probeShellFormSchema.validate(probeValues({ sleepRules: [{ server: " ", sleepSeconds: 5 }] })),
    { path: "sleepRules[0].server" },
  );
  await assert.rejects(
    probeShellFormSchema.validate(
      probeValues({ sleepRules: [{ server: "Tomcat", sleepSeconds: 0 }] }),
    ),
    { path: "sleepRules[0].sleepSeconds" },
  );
});
