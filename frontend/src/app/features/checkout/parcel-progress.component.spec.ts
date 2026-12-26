import { TestBed } from '@angular/core/testing';
import { Shipment } from '../../core/api/api.models';
import { ParcelProgressComponent } from './parcel-progress.component';

describe('ParcelProgressComponent', () => {
  function show(shipment: Partial<Shipment>): HTMLElement {
    const fixture = TestBed.createComponent(ParcelProgressComponent);
    fixture.componentRef.setInput('shipment', {
      carrier: 'KEX',
      trackingNumber: 'KEX-1',
      progress: [],
      ...shipment,
    });
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('names the latest step and marks it among all of them', () => {
    const at = '2026-12-23T03:00:00Z';
    const element = show({
      progress: [
        { step: 'PICKED_UP', at },
        { step: 'SORTED', at },
      ],
    });
    expect(element.querySelector('summary')?.textContent).toBe('ถึงศูนย์คัดแยก');
    expect(element.querySelectorAll('li').length).toBe(4);
    expect(element.querySelector('[aria-current=step]')?.textContent).toContain('ถึงศูนย์คัดแยก');
  });

  it('waits for the carrier, and says nothing about a parcel nobody follows', () => {
    expect(show({}).querySelector('summary')?.textContent).toBe('รอขนส่งเข้ารับพัสดุ');
    expect(show({ progress: null }).querySelector('details')).toBeNull();
  });
});
