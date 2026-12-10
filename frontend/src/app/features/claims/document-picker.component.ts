import { Component, EventEmitter, Input, Output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DocumentInput, DocumentType } from '../../models/claim.model';
import { codeLabel } from './claim-labels';

interface Row { documentType: DocumentType; fileName: string; mandatory: boolean; }

/**
 * Captures document metadata. The file itself would be uploaded to object storage (pre-signed URL)
 * and only its reference stored with the claim; locally a reference is derived from the file name.
 */
@Component({
  selector: 'app-document-picker',
  standalone: true,
  imports: [FormsModule],
  template: `
    <ul class="doc-list">
      @for (row of rows; track $index) {
        <li>
          <span>
            @if (row.mandatory) { <b>{{ label(row.documentType) }}</b> <span class="pill">Mandatory</span> }
            @else {
              <select [(ngModel)]="row.documentType" (change)="emit()" aria-label="Document type">
                @for (t of allTypes; track t) { <option [value]="t">{{ label(t) }}</option> }
              </select>
            }
          </span>
          <span class="btn-row">
            <input type="file" (change)="pick(row, $event)" [attr.aria-label]="'File for ' + label(row.documentType)">
            @if (row.fileName) { <span class="pill ok">{{ row.fileName }}</span> }
            @if (!row.mandatory) { <button type="button" class="ghost" (click)="remove($index)">Remove</button> }
          </span>
        </li>
      }
    </ul>
    <button type="button" class="ghost" (click)="addOther()">+ Add another document</button>
  `,
})
export class DocumentPickerComponent {
  @Input() set mandatory(types: DocumentType[] | null | undefined) {
    const extras = this.rows.filter(r => !r.mandatory);
    this.rows = [...(types ?? []).map(t => ({ documentType: t, fileName: '', mandatory: true })), ...extras];
    this.emit();
  }
  @Input() allTypes: DocumentType[] = ['CLAIM_FORM', 'PHOTOGRAPHS', 'REPAIR_ESTIMATE', 'POLICE_REPORT', 'INCIDENT_REPORT',
    'MEDICAL_REPORT', 'MEDICAL_INVOICE', 'BILL_OF_LADING', 'SURVEY_REPORT', 'COMMERCIAL_INVOICE', 'BANK_DETAILS', 'OTHER'];
  @Output() readonly documentsChange = new EventEmitter<DocumentInput[]>();

  rows: Row[] = [];
  readonly label = codeLabel;

  pick(row: Row, event: Event): void {
    const file = (event.target as HTMLInputElement).files?.[0];
    row.fileName = file ? file.name : '';
    this.emit();
  }

  addOther(): void {
    this.rows.push({ documentType: 'OTHER', fileName: '', mandatory: false });
  }

  remove(index: number): void {
    this.rows.splice(index, 1);
    this.emit();
  }

  emit(): void {
    this.documentsChange.emit(this.rows.filter(r => r.fileName).map(r => ({
      documentType: r.documentType,
      fileName: r.fileName,
      storageReference: `s3://chubb-claims-local/${Date.now()}-${encodeURIComponent(r.fileName)}`,
    })));
  }
}
