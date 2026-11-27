/** Generated from ghostvpn.config.json. Rebuild after changing the server. */
export const BAKED = {
  "host": "vpn.example.invalid",
  "port": 8443,
  "groupCode": "GHOST-GROUP-PLACEHOLDER",
  "certPin": "",
  "serverName": "London",
  "location": "London, United Kingdom",
  "countryCode": "GB"
} as const;

export function serverReady(config: typeof BAKED = BAKED): boolean {
  return (
    Boolean(config.host) &&
    !config.host.includes("example.invalid") &&
    !config.groupCode.includes("PLACEHOLDER") &&
    /^[a-f0-9]{64}$/.test(config.certPin)
  );
}
