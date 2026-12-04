import { Injectable } from '@angular/core';
import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Observable } from 'rxjs';
import { Trajectoire } from '../models/trajectoire.model';
import { ApiEndpoints } from './api-endpoints';
import { AuthService } from './auth.service';

export interface TrajectoireResponse {
  real: Trajectoire | null;
  mock: Trajectoire | null;
  warnings?: string[];
}

export interface TrajectoirePosteDefault {
  id: string;
  nom: string;
  emissionsReference: number;
  reductionBasePct: number;
  emissionsReferenceParUsager?: number | null;
  effectifTotal?: number | null;
}

@Injectable({ providedIn: 'root' })
export class TrajectoireService {
  constructor(private http: HttpClient, private auth: AuthService) {}

  private headers(): HttpHeaders {
    const token = this.auth.getToken();
    return new HttpHeaders({
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {})
    });
  }

  get(entiteId: number): Observable<TrajectoireResponse> {
    return this.http.get<TrajectoireResponse>(ApiEndpoints.Trajectoire.getByEntite(entiteId), { headers: this.headers() });
  }

  upsert(entiteId: number, payload: Trajectoire): Observable<Trajectoire> {
    return this.http.put<Trajectoire>(ApiEndpoints.Trajectoire.upsert(entiteId), payload, { headers: this.headers() });
  }

  propagateGlobal(): Observable<void> {
    return this.http.post<void>(ApiEndpoints.Trajectoire.propagateGlobal(), {}, { headers: this.headers() });
  }

  getPostesDefaults(entiteId: number, referenceYear?: number): Observable<TrajectoirePosteDefault[]> {
    const baseUrl = ApiEndpoints.Trajectoire.getPostesDefaults(entiteId);
    const url = referenceYear != null ? `${baseUrl}?referenceYear=${encodeURIComponent(referenceYear)}` : baseUrl;
    return this.http.get<TrajectoirePosteDefault[]>(url, { headers: this.headers() });
  }
}
