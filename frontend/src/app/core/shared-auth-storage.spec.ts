import { SharedAuthStorage } from './shared-auth-storage';

describe('SharedAuthStorage', () => {
  const storage = new SharedAuthStorage();

  afterEach(() => ['access_token', 'nonce', 'PKCE_verifier'].forEach(key => storage.removeItem(key)));

  it('lưu token ở nơi dùng chung cho mọi tab', () => {
    storage.setItem('access_token', 'abc');
    expect(localStorage.getItem('access_token')).toBe('abc');
    expect(storage.getItem('access_token')).toBe('abc');
    storage.removeItem('access_token');
    expect(localStorage.getItem('access_token')).toBeNull();
  });

  it('giữ mã tạm của lần đăng nhập riêng từng tab', () => {
    for (const key of ['nonce', 'PKCE_verifier']) {
      storage.setItem(key, 'x');
      expect(sessionStorage.getItem(key)).toBe('x');
      expect(localStorage.getItem(key)).toBeNull();
    }
  });
});