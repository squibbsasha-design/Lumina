//! Route the native HYPass login transport to this installation's local server.
//! No system DNS/proxy/certificate-store changes; unrelated hosts pass through.
use std::{collections::HashSet, ffi::c_void, sync::Mutex};
use anyhow::{anyhow, Result};
use ilhook::x64::Registers;
use windows::{core::s, Win32::{Foundation::{GetLastError, SetLastError},
    System::LibraryLoader::{GetProcAddress, LoadLibraryA}}};
use crate::interceptor::Interceptor;

static CONNECTIONS: Mutex<Option<HashSet<usize>>> = Mutex::new(None);
static LOCAL_HOST: [u16; 10] = [49,50,55,46,48,46,48,46,49,0];
type Connect = unsafe extern "system" fn(usize, *const u16, u16, u32) -> usize;
type OpenRequest = unsafe extern "system" fn(usize,*const u16,*const u16,*const u16,*const u16,*const *const u16,u32) -> usize;
type Close = unsafe extern "system" fn(usize) -> i32;

#[link(name="winhttp")]
extern "system" {
    fn WinHttpSetOption(handle: usize, option: u32, buffer: *const c_void, length: u32) -> i32;
}

fn log(message: &str) {
    use std::io::Write;
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true)
                .open(dir.join("lumina-native-login.log")) {
                let _ = writeln!(f, "{message}");
            }
        }
    }
}

unsafe fn wide(ptr: *const u16) -> String {
    if ptr.is_null() { return String::new(); }
    let mut len = 0;
    while len < 2048 && *ptr.add(len) != 0 { len += 1; }
    String::from_utf16_lossy(std::slice::from_raw_parts(ptr,len))
}

fn is_login_host(host: &str) -> bool {
    host.eq_ignore_ascii_case("hk4e-sdk-os.hoyoverse.com")
}

fn local_dispatch_enabled() -> bool {
    std::env::current_exe().ok().and_then(|p| p.parent().map(|d| d.join("lumina_dispatch.txt")))
        .and_then(|p| std::fs::read_to_string(p).ok())
        .is_some_and(|s| matches!(s.trim(), "https://127.0.0.1" | "https://127.0.0.1:443"))
}

pub unsafe fn install() -> Result<Interceptor> {
    if !local_dispatch_enabled() {
        log("Native routing inactive: local HTTPS dispatch is not configured.");
        return Ok(Interceptor::new());
    }
    install_hooks()
}

unsafe fn install_hooks() -> Result<Interceptor> {
    let module = LoadLibraryA(s!("winhttp.dll"))?;
    let mut hooks = Interceptor::new();
    // Install request/cleanup hooks first so no redirected handle is untracked.
    hooks.replace(GetProcAddress(module,s!("WinHttpOpenRequest")).ok_or_else(|| anyhow!("WinHttpOpenRequest missing"))? as usize, open_request)?;
    hooks.replace(GetProcAddress(module,s!("WinHttpCloseHandle")).ok_or_else(|| anyhow!("WinHttpCloseHandle missing"))? as usize, close_handle)?;
    hooks.replace(GetProcAddress(module,s!("WinHttpConnect")).ok_or_else(|| anyhow!("WinHttpConnect missing"))? as usize, connect)?;
    log("Native login routing installed: hk4e-sdk-os.hoyoverse.com -> https://127.0.0.1:443");
    Ok(hooks)
}

unsafe extern "win64" fn connect(reg: *mut Registers, original: usize, _: usize) -> usize {
    let original: Connect = std::mem::transmute(original);
    let r = &*reg;
    let host = wide(r.rdx as *const u16);
    let redirect = is_login_host(&host) && r.r8 as u16 == 443;
    let result = original(r.rcx as usize, if redirect { LOCAL_HOST.as_ptr() } else {r.rdx as *const u16}, r.r8 as u16, r.r9 as u32);
    let error = GetLastError();
    if result != 0 && redirect {
        if let Ok(mut handles) = CONNECTIONS.lock() { handles.get_or_insert_with(HashSet::new).insert(result); }
        log("Native login connection redirected to 127.0.0.1:443");
    }
    SetLastError(error);
    result
}

unsafe extern "win64" fn open_request(reg: *mut Registers, original: usize, _: usize) -> usize {
    let original: OpenRequest = std::mem::transmute(original);
    let r = &*reg;
    let stack = r.rsp as *const usize;
    let local = CONNECTIONS.lock().ok().is_some_and(|h| h.as_ref().is_some_and(|h| h.contains(&(r.rcx as usize))));
    let result = original(r.rcx as usize,r.rdx as *const u16,r.r8 as *const u16,r.r9 as *const u16,
        *stack.add(5) as *const u16,*stack.add(6) as *const *const u16,*stack.add(7) as u32);
    let error = GetLastError();
    if result != 0 && local {
        // Trust the self-signed development server only on redirected loopback requests.
        // Keep name/expiry checks enabled and leave all other requests untouched.
        let flags: u32 = 0x100; // SECURITY_FLAG_IGNORE_UNKNOWN_CA
        let ok = WinHttpSetOption(result,31,&flags as *const u32 as *const c_void,4);
        let path = wide(r.r8 as *const u16);
        log(&format!("Native login request: {} (local certificate option={ok})",path.split('?').next().unwrap_or("")));
    }
    SetLastError(error);
    result
}

unsafe extern "win64" fn close_handle(reg: *mut Registers, original: usize, _: usize) -> usize {
    let original: Close = std::mem::transmute(original);
    let handle = (*reg).rcx as usize;
    if let Ok(mut handles) = CONNECTIONS.lock() { if let Some(h) = handles.as_mut() {h.remove(&handle);} }
    original(handle) as usize
}

#[cfg(test)]
mod tests {
    use super::*;
    #[link(name="winhttp")]
    extern "system" {
        fn WinHttpOpen(agent:*const u16,access:u32,proxy:*const u16,bypass:*const u16,flags:u32)->usize;
        fn WinHttpConnect(session:usize,host:*const u16,port:u16,reserved:u32)->usize;
        fn WinHttpOpenRequest(connect:usize,verb:*const u16,path:*const u16,version:*const u16,referer:*const u16,accept:*const *const u16,flags:u32)->usize;
        fn WinHttpSendRequest(request:usize,headers:*const u16,headers_len:u32,data:*const u8,data_len:u32,total:u32,context:usize)->i32;
        fn WinHttpReceiveResponse(request:usize,reserved:*const c_void)->i32;
        fn WinHttpReadData(request:usize,buffer:*mut u8,len:u32,read:*mut u32)->i32;
        fn WinHttpCloseHandle(handle:usize)->i32;
    }
    fn w(s:&str)->Vec<u16>{s.encode_utf16().chain(Some(0)).collect()}
    #[test]
    fn routes_only_exact_login_host() {
        assert!(is_login_host("hk4e-sdk-os.hoyoverse.com"));
        assert!(!is_login_host("example.com"));
        assert!(!is_login_host("hk4e-sdk-os.hoyoverse.com.example.com"));
    }
    #[test]
    #[ignore = "requires the local Lumina HTTPS server on 443"]
    fn native_login_reaches_local_server_without_credentials() {
        unsafe {
            let hooks=install_hooks().unwrap();
            let session=WinHttpOpen(w("Lumina routing verification").as_ptr(),1,std::ptr::null(),std::ptr::null(),0);
            assert_ne!(session,0);
            let conn=WinHttpConnect(session,w("hk4e-sdk-os.hoyoverse.com").as_ptr(),443,0);
            assert_ne!(conn,0);
            let req=WinHttpOpenRequest(conn,w("POST").as_ptr(),w("/hk4e_global/account/ma-passport/api/appLoginByPassword").as_ptr(),std::ptr::null(),std::ptr::null(),std::ptr::null(),0x800000);
            assert_ne!(req,0);
            let headers=w("Content-Type: application/json\r\n");
            assert_ne!(WinHttpSendRequest(req,headers.as_ptr(),u32::MAX,b"{}".as_ptr(),2,2,0),0,"send error {:?}",GetLastError());
            assert_ne!(WinHttpReceiveResponse(req,std::ptr::null()),0,"response error {:?}",GetLastError());
            let mut body=Vec::new();
            loop { let mut buf=[0u8;4096]; let mut read=0; assert_ne!(WinHttpReadData(req,buf.as_mut_ptr(),4096,&mut read),0); if read==0 {break;} body.extend_from_slice(&buf[..read as usize]); }
            let body=String::from_utf8(body).unwrap();
            assert!(body.contains("Missing credentials"),"Unexpected local validation response: {body}");
            WinHttpCloseHandle(req); WinHttpCloseHandle(conn); WinHttpCloseHandle(session);
            assert!(CONNECTIONS.lock().unwrap().as_ref().unwrap().is_empty());
            drop(hooks);
        }
    }
}
