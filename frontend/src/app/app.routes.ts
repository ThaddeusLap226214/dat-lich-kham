import { Routes } from '@angular/router';
import { LayoutComponent } from './layout/layout.component';
import { APP_PAGES } from './core/app-pages';
import { roleGuard } from './core/role.guard';

const pageOf = (path: string) => APP_PAGES.find(p => p.path === path);

const skeletonRoutes: Routes = APP_PAGES
  .filter(p => !p.implemented)
  .map(p => ({
    path: p.path,
    loadComponent: () => import('./features/skeleton/skeleton-page.component').then(m => m.SkeletonPageComponent),
    canActivate: [roleGuard],
    data: { page: p }
  }));

// Trang MPI cũ ngoài phạm vi đề tài: giữ route để xem lại, không đưa vào menu
const legacyMpiRoutes: Routes = [
  {
    path: 'patient-import',
    loadComponent: () => import('./features/patient-import/pages/patient-import-page.component')
      .then(m => m.PatientImportPageComponent)
  },
  {
    path: 'dashboard',
    loadComponent: () => import('./features/dashboard/pages/dashboard-page.component')
      .then(m => m.DashboardPageComponent)
  },
  {
    path: 'facilities',
    loadComponent: () => import('./features/facility/pages/facilities-page.component')
      .then(m => m.FacilitiesPageComponent)
  },
  {
    path: 'source-systems',
    loadComponent: () => import('./features/source-system/pages/source-systems-page.component')
      .then(m => m.SourceSystemsPageComponent)
  }
];

export const routes: Routes = [
  {
    path: '',
    component: LayoutComponent,
    children: [
      {
        path: '',
        loadComponent: () => import('./features/home/home-page.component').then(m => m.HomePageComponent)
      },
      {
        path: 'my-patients',
        canActivate: [roleGuard],
        data: { page: pageOf('my-patients') },
        loadComponent: () => import('./features/patient/pages/my-patients-page.component')
          .then(m => m.MyPatientsPageComponent)
      },
      {
        path: 'duplicate-queue',
        canActivate: [roleGuard],
        data: { page: pageOf('duplicate-queue') },
        loadComponent: () => import('./features/duplicate-queue/pages/duplicate-queue-page.component')
          .then(m => m.DuplicateQueuePageComponent)
      },
      {
        path: 'patients',
        canActivate: [roleGuard],
        data: { page: pageOf('patients') },
        loadComponent: () => import('./features/patient/pages/patients-page.component')
          .then(m => m.PatientsPageComponent)
      },
      {
        path: 'patient-masters',
        canActivate: [roleGuard],
        data: { page: pageOf('patient-masters') },
        loadComponent: () => import('./features/patient-master/pages/patient-master-page.component')
          .then(m => m.PatientMasterPageComponent)
      },
      {
        path: 'patient-masters/:id',
        canActivate: [roleGuard],
        data: { page: pageOf('patient-masters') },
        loadComponent: () => import('./features/patient-master/pages/patient-master-detail-page/patient-master-detail-page.component')
          .then(m => m.PatientMasterDetailPageComponent)
      },
      {
        path: 'register',
        canActivate: [roleGuard],
        data: { page: pageOf('register') },
        loadComponent: () => import('./features/account/pages/register-page.component')
          .then(m => m.RegisterPageComponent)
      },
      {
        path: 'admin/accounts',
        canActivate: [roleGuard],
        data: { page: pageOf('admin/accounts') },
        loadComponent: () => import('./features/account/pages/accounts-page.component')
          .then(m => m.AccountsPageComponent)
      },
      {
        path: 'admin/reminders',
        canActivate: [roleGuard],
        data: { page: pageOf('admin/reminders') },
        loadComponent: () => import('./features/reminders/pages/reminder-logs-page.component')
          .then(m => m.ReminderLogsPageComponent)
      },
      {
        path: 'admin/message-templates',
        canActivate: [roleGuard],
        data: { page: pageOf('admin/message-templates') },
        loadComponent: () => import('./features/reminders/pages/message-templates-page.component')
          .then(m => m.MessageTemplatesPageComponent)
      },
      {
        path: 'lich-kham-bac-si',
        loadComponent: () => import('./features/schedule/public-schedule-page.component')
          .then(m => m.PublicSchedulePageComponent)
      },
      {
        path: 'trang-thai-he-thong',
        canActivate: [roleGuard],
        data: { page: pageOf('trang-thai-he-thong') },
        loadComponent: () => import('./features/system/system-status-page.component')
          .then(m => m.SystemStatusPageComponent)
      },
      {
        path: 'booking',
        canActivate: [roleGuard],
        data: { page: pageOf('booking') },
        loadComponent: () => import('./features/booking/pages/booking-page.component')
          .then(m => m.BookingPageComponent)
      },
      {
        path: 'appointments',
        loadComponent: () => import('./features/appointments/pages/appointments-page.component')
          .then(m => m.AppointmentsPageComponent)
      },
      {
        path: 'doctors',
        canActivate: [roleGuard],
        data: { page: pageOf('doctors') },
        loadComponent: () => import('./features/provider/pages/doctors-page.component')
          .then(m => m.DoctorsPageComponent)
      },
      {
        path: 'admin/catalog',
        canActivate: [roleGuard],
        data: { page: pageOf('admin/catalog') },
        loadComponent: () => import('./features/provider/pages/admin-catalog-page.component')
          .then(m => m.AdminCatalogPageComponent)
      },
      {
        path: 'admin/work-schedules',
        canActivate: [roleGuard],
        data: { page: pageOf('admin/work-schedules') },
        loadComponent: () => import('./features/provider/pages/work-schedules-page.component')
          .then(m => m.WorkSchedulesPageComponent)
      },
      {
        path: 'my-appointments',
        canActivate: [roleGuard],
        data: { page: pageOf('my-appointments') },
        loadComponent: () => import('./features/appointments/pages/my-appointments-page.component')
          .then(m => m.MyAppointmentsPageComponent)
      },
      {
        path: 'doctor-agenda',
        canActivate: [roleGuard],
        data: { page: pageOf('doctor-agenda') },
        loadComponent: () => import('./features/appointments/pages/doctor-agenda-page.component')
          .then(m => m.DoctorAgendaPageComponent)
      },
      {
        path: 'ui-kit',
        loadComponent: () => import('./features/ui-kit/ui-kit-page.component').then(m => m.UiKitPageComponent)
      },
      ...skeletonRoutes,
      ...legacyMpiRoutes,
      { path: '**', redirectTo: '' }
    ]
  }
];
