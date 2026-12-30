import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { EMPTY, catchError, throwError } from 'rxjs';
import { environment } from '../../environments/environment';
import { IdentityService } from './identity.service';

// Gắn Authorization: Bearer <token> vào mọi request gửi tới Gateway. Token hết hạn hoặc Gateway trả 401 → đăng nhập lại
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(environment.apiUrl)) {
    return next(req);
  }
  const identity = inject(IdentityService);
  if (!identity.syncAccount()) {
    return EMPTY;
  }
  const token = identity.accessToken();
  if (!token && identity.hasStoredToken()) {
    identity.sessionExpired();
    return EMPTY;
  }
  const outgoing = token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
  return next(outgoing).pipe(
    catchError((err: unknown) => {
      // Tab khác vừa lấy token mới thì 401 của token cũ không được xóa token mới
      if (token && err instanceof HttpErrorResponse && err.status === 401 && identity.isStoredToken(token)) {
        identity.sessionExpired();
      }
      return throwError(() => err);
    })
  );
};
