import { OAuthStorage } from 'angular-oauth2-oidc';

// Mã tạm của một lần đăng nhập: để riêng từng tab, hai tab cùng đăng nhập không ghi đè nhau
const PER_TAB_KEYS = ['nonce', 'PKCE_verifier'];

// Token dùng chung cho mọi tab, nên một trình duyệt chỉ có một tài khoản
export class SharedAuthStorage extends OAuthStorage {
  override getItem(key: string): string | null {
    return this.storeFor(key).getItem(key);
  }

  override setItem(key: string, data: string): void {
    this.storeFor(key).setItem(key, data);
  }

  override removeItem(key: string): void {
    this.storeFor(key).removeItem(key);
  }

  private storeFor(key: string): Storage {
    return PER_TAB_KEYS.includes(key) ? sessionStorage : localStorage;
  }
}
