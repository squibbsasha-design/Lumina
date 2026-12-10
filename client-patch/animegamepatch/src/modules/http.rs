use std::ffi::CString;

use super::{MhyContext, MhyModule, ModuleType};
use crate::marshal;
use anyhow::Result;
use ilhook::x64::Registers;
use crate::util;

const WEB_REQUEST_UTILS_MAKE_INITIAL_URL: &str = "55 41 56 56 57 53 48 81 EC ?? ?? ?? ?? 48 8D AC 24 ?? ?? ?? ?? 48 C7 45 ?? ?? ?? ?? ?? 48 89 D6 48 89 CF 48 8B 0D ?? ?? ?? ??";
const BROWSER_LOAD_URL: &str = "41 B0 01 E9 08 00 00 00 0F 1F 84 00 00 00 00 00 56 57";
const BROWSER_LOAD_URL_OFFSET: usize = 0x10;

/// Where dispatch requests get sent.
///
/// Read once from lumina_dispatch.txt beside the game executable if it exists,
/// otherwise the default below. Having it in a file means pointing the client at a
/// different server is a text edit rather than a rebuild of this dll. The game
/// folder is used rather than C:\ because the root needs administrator rights to
/// write to.
fn dispatch_target() -> &'static str {
    use std::sync::OnceLock;
    static TARGET: OnceLock<String> = OnceLock::new();
    TARGET.get_or_init(|| {
        let from_file = std::fs::read_to_string("lumina_dispatch.txt")
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        let target = from_file.unwrap_or_else(|| "http://127.0.0.1:8088".to_string());
        println!("dispatch target: {target}");
        log_http(&format!("DISPATCH TARGET: {target}"));
        target
    })
}

fn log_http(msg: &str) {
    use std::io::Write;
    if let Ok(mut f) = std::fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open("C:\\patch_log.txt")
    {
        let _ = writeln!(f, "{}", msg);
    }
}

pub struct Http;

impl MhyModule for MhyContext<Http> {
    unsafe fn init(&mut self) -> Result<()> {

        let web_request_utils_make_initial_url = util::pattern_scan_il2cpp(self.assembly_name, WEB_REQUEST_UTILS_MAKE_INITIAL_URL);
        if let Some(addr) = web_request_utils_make_initial_url {
            println!("web_request_utils_make_initial_url: {:x}", addr as usize);
            self.interceptor.attach(
                addr as usize,
                on_make_initial_url,
            )?;
        }
        else
        {
            println!("Failed to find web_request_utils_make_initial_url");
        }

        let browser_load_url = util::pattern_scan_il2cpp(self.assembly_name, BROWSER_LOAD_URL);
        if let Some(addr) = browser_load_url {
            let addr_offset = addr as usize + BROWSER_LOAD_URL_OFFSET;
            println!("browser_load_url: {:x}", addr_offset);
            self.interceptor.attach(
                addr_offset,
                on_browser_load_url,
            )?;
        }
        else
        {
            println!("Failed to find browser_load_url");
        }
        
        Ok(())
    }

    unsafe fn de_init(&mut self) -> Result<()> {
        Ok(())
    }

    fn get_module_type(&self) -> super::ModuleType {
        ModuleType::Http
    }
}

/// Should this url be pointed at the private server?
///
/// Only remote http(s) urls. The client also loads its local web resources
/// through the same call (file:// paths under AppData\LocalLow), and rewriting
/// those sends them to the dispatch server, where they 404 and the webview
/// renders nothing -- a white screen with no error.
fn should_redirect(url: &str) -> bool {
    let lower = url.to_ascii_lowercase();
    if !(lower.starts_with("http://") || lower.starts_with("https://")) {
        return false;
    }
    // already pointed at us
    !lower.starts_with("http://127.0.0.1") && !lower.starts_with("http://localhost")
}

unsafe extern "win64" fn on_make_initial_url(reg: *mut Registers, _: usize) {
    let str_length = *((*reg).rcx.wrapping_add(16) as *const u32);
    let str_ptr = (*reg).rcx.wrapping_add(20) as *const u8;

    let slice = std::slice::from_raw_parts(str_ptr, (str_length * 2) as usize);
    let url = String::from_utf16le(slice).unwrap();

    if !should_redirect(&url) {
        log_http(&format!("MAKE_INITIAL_URL (LOCAL, left alone): {url}"));
        return;
    }

    let mut new_url = String::from(dispatch_target());

    url.split('/').skip(3).for_each(|s| {
        new_url.push_str("/");
        new_url.push_str(s);
    });

    println!("Redirect: {url} -> {new_url}");
    log_http(&format!("MAKE_INITIAL_URL: {url} -> {new_url}"));
    (*reg).rcx =
        marshal::ptr_to_string_ansi(CString::new(new_url.as_str()).unwrap().as_c_str()) as u64;
}

unsafe extern "win64" fn on_browser_load_url(reg: *mut Registers, _: usize) {
    let str_length = *((*reg).rdx.wrapping_add(16) as *const u32);
    let str_ptr = (*reg).rdx.wrapping_add(20) as *const u8;

    let slice = std::slice::from_raw_parts(str_ptr, (str_length * 2) as usize);
    let url = String::from_utf16le(slice).unwrap();

    if !should_redirect(&url) {
        log_http(&format!("BROWSER_LOAD_URL (LOCAL, left alone): {url}"));
        return;
    }

    let mut new_url = String::from(dispatch_target());
    url.split('/').skip(3).for_each(|s| {
        new_url.push_str("/");
        new_url.push_str(s);
    });

    println!("Browser::LoadURL: {url} -> {new_url}");
    log_http(&format!("BROWSER_LOAD_URL: {url} -> {new_url}"));

    (*reg).rdx =
        marshal::ptr_to_string_ansi(CString::new(new_url.as_str()).unwrap().as_c_str()) as u64;
}
