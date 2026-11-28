export type Risk = "safe" | "caution" | "danger" | "unknown";

export type LinkVerdict = {
  url: string;
  host: string;
  risk: Risk;
  title: string;
  reasons: string[];
  sources: string[];
};

const RISKY_TLDS = new Set([
  "zip", "mov", "tk", "ml", "ga", "cf", "gq", "xyz", "top", "click", "country",
  "stream", "download", "loan", "win", "review", "accountants", "date", "racing",
  "bid", "trade", "webcam", "work",
]);
const BRANDS = [
  "google", "gmail", "youtube", "facebook", "instagram", "whatsapp", "apple", "icloud",
  "microsoft", "outlook", "office", "paypal", "amazon", "netflix", "steam", "discord",
  "bank", "chase", "wellsfargo", "hsbc", "barclays", "revolut", "ghostflix", "ghostvpn", "ghostgames",
];

export function inspectLink(raw: string, listedHost = false, listedUrl = false): LinkVerdict {
  const sources = ["Heuristics"];
  const trimmed = raw.trim();
  const url = !trimmed ? ""
    : /^(https?:|javascript:|data:|file:)/i.test(trimmed) ? trimmed
    : `https://${trimmed}`;
  if (!url) return { url: raw, host: "", risk: "unknown", title: "Nothing to check", reasons: ["Paste a link first."], sources };
  if (/^(javascript:|data:|file:)/i.test(url)) {
    return { url, host: "", risk: "danger", title: "Don't open this", reasons: ["This isn't a web link (javascript, data or file)."], sources };
  }
  let parsed: URL;
  try { parsed = new URL(url); } catch {
    return { url, host: "", risk: "caution", title: "That doesn't look like a link", reasons: ["The address couldn't be parsed."], sources };
  }
  const host = parsed.hostname.toLowerCase().replace(/\.$/, "");
  const reasons: string[] = [];
  if (parsed.username || (url.includes("@") && url.indexOf("@") < (url.indexOf("/", url.indexOf("://") + 3) || url.length))) {
    reasons.push("The link hides a username before the real site (@).");
  }
  if (/^\d{1,3}(\.\d{1,3}){3}$/.test(host) || host.includes(":")) {
    reasons.push("The host is a raw IP address, which phishing kits often use.");
  }
  if (host.split(".").some((p) => p.startsWith("xn--")) || /[^\x00-\x7F]/.test(host)) {
    reasons.push("International / punycode letters can mimic a known site.");
  }
  const tld = host.split(".").pop() || "";
  if (RISKY_TLDS.has(tld)) reasons.push(`“.${tld}” is often used for throwaway phishing domains.`);
  const port = parsed.port ? Number(parsed.port) : 0;
  if (port && ![80, 443, 8080, 8443].includes(port)) reasons.push(`Unusual port ${port}.`);
  if (url.length > 180) reasons.push("Unusually long address.");
  const labels = host.split(".");
  if (labels.length >= 5) reasons.push("Lots of subdomains, which can hide the real site.");
  if (parsed.protocol === "http:" && /login|signin|account|password|verify|wallet|bank/i.test(parsed.pathname)) {
    reasons.push("A sign-in page served over plain HTTP.");
  }
  const registrable = labels.slice(-2).join(".");
  for (const brand of BRANDS) {
    if (registrable === brand || registrable.startsWith(`${brand}.`)) continue;
    const compact = labels.slice(0, -1).join("");
    if (compact.includes(brand) && !host.endsWith(`.${brand}`) && host !== brand) {
      reasons.push(`The domain looks like “${brand}” but isn't that site.`);
      break;
    }
  }
  if (listedUrl || listedHost) {
    sources.push("OpenPhish");
    reasons.push(listedUrl ? "Listed as a live phishing URL on the public OpenPhish feed." : "This host appears on the public OpenPhish feed.");
  }
  const risk: Risk = listedUrl || listedHost ? "danger"
    : reasons.some((r) => /mimic|looks like|javascript|raw IP/i.test(r)) ? "danger"
    : reasons.length ? "caution" : "safe";
  const title = risk === "danger" ? "Don't open this" : risk === "caution" ? "Be careful" : risk === "safe" ? "Nothing obvious found" : "Couldn't check";
  return {
    url, host, risk, title, sources,
    reasons: reasons.length ? reasons : ["No red flags in the address, and it's not on the public OpenPhish feed we last fetched. That isn't a guarantee — stay cautious with unexpected links."],
  };
}
