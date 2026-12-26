import { TestBed } from '@angular/core/testing';
import { SizeChartFieldsComponent } from './size-chart-fields.component';

describe('SizeChartFieldsComponent', () => {
  it('starts with the sizes of the product and keeps a value for every measure', () => {
    const fixture = TestBed.createComponent(SizeChartFieldsComponent);
    fixture.componentRef.setInput('chart', null);
    fixture.componentRef.setInput('sizes', ['S', 'M']);
    fixture.detectChanges();
    const fields = fixture.componentInstance;

    fields.start();
    fields.nameMeasure(0, 'Chest');
    fields.setValue(1, 0, '96');
    fields.addMeasure();
    fields.nameMeasure(1, 'Length');
    fields.setValue(1, 1, '70');
    fields.addRow();
    fields.updateRow(2, { size: 'L' });
    expect(fields.chart()).toEqual({
      measures: ['Chest', 'Length'],
      rows: [
        { size: 'S', values: ['', ''] },
        { size: 'M', values: ['96', '70'] },
        { size: 'L', values: ['', ''] },
      ],
    });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('tbody tr')).toHaveLength(3);

    fields.removeMeasure(0);
    fields.removeRow(0);
    expect(fields.chart()).toEqual({
      measures: ['Length'],
      rows: [
        { size: 'M', values: ['70'] },
        { size: 'L', values: [''] },
      ],
    });
  });
});
