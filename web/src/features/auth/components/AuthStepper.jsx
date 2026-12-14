import { Fragment } from 'react';

export default function AuthStepper({ labels, step }) {
  return (
    <div className="register-stepper" role="list" aria-label="Tiến trình">
      {labels.map((label, index) => {
        const number = index + 1;
        const completed = number < step;
        const active = number === step;

        return (
          <Fragment key={label}>
            {index > 0 && (
              <span className={`register-step-line ${number <= step ? 'done' : ''}`} aria-hidden="true" />
            )}
            <div
              className={`register-step ${active ? 'active' : ''} ${completed ? 'done' : ''}`}
              role="listitem"
              aria-current={active ? 'step' : undefined}
            >
              <span className="register-step-badge" aria-hidden="true">{completed ? '✓' : number}</span>
              <span className="register-step-label">{label}</span>
            </div>
          </Fragment>
        );
      })}
    </div>
  );
}
