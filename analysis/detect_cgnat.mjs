import dgram from "node:dgram";
import http from "node:http";
import https from "node:https";
import os from "node:os";

function getText(url, options = {}) {
  return new Promise((resolve, reject) => {
    const client = url.startsWith("https:") ? https : http;
    const request = client.request(url, { ...options, timeout: 5000 }, (response) => {
      let body = "";
      response.setEncoding("utf8");
      response.on("data", (chunk) => (body += chunk));
      response.on("end", () => resolve({ status: response.statusCode, headers: response.headers, body }));
    });
    request.on("timeout", () => request.destroy(new Error("timeout")));
    request.on("error", reject);
    if (options.body) request.write(options.body);
    request.end();
  });
}

function isNonPublic(ip) {
  const parts = ip.split(".").map(Number);
  if (parts.length !== 4 || parts.some((part) => !Number.isInteger(part) || part < 0 || part > 255)) return null;
  const [a, b] = parts;
  return (
    a === 10 ||
    a === 127 ||
    (a === 169 && b === 254) ||
    (a === 172 && b >= 16 && b <= 31) ||
    (a === 192 && b === 168) ||
    (a === 100 && b >= 64 && b <= 127)
  );
}

function discoverUpnp() {
  return new Promise((resolve) => {
    const socket = dgram.createSocket("udp4");
    const locations = new Set();
    socket.on("message", (message) => {
      const text = message.toString("utf8");
      const match = text.match(/^location:\s*(.+)$/im);
      if (match) locations.add(match[1].trim());
    });
    socket.on("error", () => {});
    socket.bind(0, () => {
      const request = Buffer.from(
        "M-SEARCH * HTTP/1.1\r\n" +
          "HOST: 239.255.255.250:1900\r\n" +
          'MAN: "ssdp:discover"\r\n' +
          "MX: 2\r\n" +
          "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n",
      );
      socket.send(request, 1900, "239.255.255.250");
    });
    setTimeout(() => {
      socket.close();
      resolve([...locations]);
    }, 3500);
  });
}

function xmlValue(xml, tag) {
  const match = xml.match(new RegExp(`<${tag}[^>]*>([\\s\\S]*?)</${tag}>`, "i"));
  return match ? match[1].trim() : null;
}

async function upnpExternalIp(location) {
  const description = await getText(location);
  const services = [...description.body.matchAll(/<service>([\s\S]*?)<\/service>/gi)];
  for (const serviceMatch of services) {
    const service = serviceMatch[1];
    const serviceType = xmlValue(service, "serviceType");
    if (!serviceType || !/(WANIPConnection|WANPPPConnection)/i.test(serviceType)) continue;
    const controlUrl = xmlValue(service, "controlURL");
    if (!controlUrl) continue;
    const endpoint = new URL(controlUrl, location).toString();
    const body =
      '<?xml version="1.0"?>' +
      '<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">' +
      `<s:Body><u:GetExternalIPAddress xmlns:u="${serviceType}"></u:GetExternalIPAddress></s:Body>` +
      "</s:Envelope>";
    const response = await getText(endpoint, {
      method: "POST",
      headers: {
        "Content-Type": 'text/xml; charset="utf-8"',
        SOAPAction: `"${serviceType}#GetExternalIPAddress"`,
        "Content-Length": Buffer.byteLength(body),
      },
      body,
    });
    const ip = xmlValue(response.body, "NewExternalIPAddress");
    if (ip) return { ip, endpoint, serviceType };
  }
  return null;
}

const adapters = [];
for (const [name, addresses] of Object.entries(os.networkInterfaces())) {
  for (const address of addresses ?? []) {
    if (address.family === "IPv4" && !address.internal) {
      adapters.push({ name, address: address.address, cidr: address.cidr, nonPublic: isNonPublic(address.address) });
    }
  }
}

let publicIp = null;
let publicIpError = null;
try {
  const response = await getText("https://api.ipify.org");
  publicIp = response.body.trim();
} catch (error) {
  publicIpError = error.message;
}

const locations = await discoverUpnp();
const upnpResults = [];
for (const location of locations) {
  try {
    const result = await upnpExternalIp(location);
    if (result) upnpResults.push({ location, ...result });
  } catch (error) {
    upnpResults.push({ location, error: error.message });
  }
}

let conclusion;
const routerIp = upnpResults.find((result) => result.ip)?.ip ?? null;
if (routerIp && isNonPublic(routerIp) === true) {
  conclusion = "CGNAT_OR_UPSTREAM_NAT_DETECTED";
} else if (routerIp && publicIp && routerIp === publicIp && isNonPublic(routerIp) === false) {
  conclusion = "PUBLIC_ROUTER_IPV4_MATCHES_INTERNET_IPV4";
} else if (routerIp && publicIp && routerIp !== publicIp) {
  conclusion = "ROUTER_AND_INTERNET_IPV4_DIFFER_DOUBLE_NAT_OR_CGNAT";
} else {
  conclusion = "INCONCLUSIVE_UPNP_EXTERNAL_ADDRESS_UNAVAILABLE";
}

console.log(JSON.stringify({ adapters, publicIp, publicIpError, upnpLocations: locations, upnpResults, conclusion }, null, 2));
