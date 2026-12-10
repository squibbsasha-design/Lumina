use std::ffi::CStr;

use super::{MhyContext, MhyModule, ModuleType};
use anyhow::Result;
use ilhook::x64::Registers;
use windows::{
    core::s,
    Win32::System::LibraryLoader::{GetModuleHandleA, GetProcAddress},
};

pub struct CcpBlocker;

impl MhyModule for MhyContext<CcpBlocker> {
    unsafe fn init(&mut self) -> Result<()> {
        let winsock2 = GetModuleHandleA(s!("Ws2_32.dll")).unwrap();
        let getaddrinfo = GetProcAddress(winsock2, s!("getaddrinfo")).unwrap();

        self.interceptor
            .attach(getaddrinfo as usize, on_getaddrinfo)
    }

    unsafe fn de_init(&mut self) -> Result<()> {
        Ok(())
    }

    fn get_module_type(&self) -> super::ModuleType {
        ModuleType::CcpBlocker
    }
}

fn log_host(action: &str, host: &str) {
    use std::io::Write;
    if let Ok(mut f) = std::fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open("C:\\patch_log.txt")
    {
        let _ = writeln!(f, "{} {}", action, host);
    }
}

unsafe extern "win64" fn on_getaddrinfo(reg: *mut Registers, _: usize) {
    let host_ptr = (*reg).rcx as *const i8;
    let host = CStr::from_ptr(host_ptr).to_string_lossy().into_owned();

    if host == "dispatchosglobal.yuanshen.com" || host == "dispatchcnglobal.yuanshen.com" {
        // The client's query_cur_region still resolves this domain directly (it does
        // not go through the URL-rewrite hooks), so it must reach the local server.
        // Redirecting to 127.0.0.1 (rather than blocking to 0.0.0.0) lets the hosts
        // file / local Lumina on 443 answer it.
        log_host("REDIRECT->127.0.0.1", &host);
        std::ptr::copy_nonoverlapping(c"127.0.0.1".as_ptr(), (*reg).rcx as *mut i8, 10);
    } else if host.ends_with("hoyoverse.com") || host.ends_with("mihoyo.com") {
        log_host("REDIRECT->127.0.0.1", &host);
        std::ptr::copy_nonoverlapping(c"127.0.0.1".as_ptr(), (*reg).rcx as *mut i8, 10);
    }
}
