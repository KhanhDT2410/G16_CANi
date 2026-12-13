import { ArrowLeft, ArrowRight, BookOpen } from 'lucide-react';
import { Link } from 'react-router-dom';
import { EO_GUIDES, getEoGuideUrl } from '../types/eoGuides.constants';
import './EoUserGuides.css';

export default function EoUserGuides({ guideId }) {
  const guide = EO_GUIDES.find(({ id }) => id === guideId);

  if (guide) {
    return (
      <article className="eo-guide-panel eo-guide-article" aria-labelledby="eo-guide-title">
        <Link className="eo-guide-back" to={getEoGuideUrl()}>
          <ArrowLeft size={16} aria-hidden="true" /> Danh sách hướng dẫn
        </Link>
        <header>
          <h2 id="eo-guide-title">{guide.title}</h2>
          <p>{guide.summary}</p>
        </header>
        <section>
          <h3>Trước khi bắt đầu</h3>
          <p>{guide.before}</p>
        </section>
        <section>
          <h3>Các bước thực hiện</h3>
          <ol>
            {guide.steps.map((step) => <li key={step}>{step}</li>)}
          </ol>
        </section>
        <section>
          <h3>Kết quả cần kiểm tra</h3>
          <p>{guide.result}</p>
        </section>
        <section className="eo-guide-tip">
          <h3>Nếu gặp vướng mắc</h3>
          <p>{guide.troubleshooting}</p>
        </section>
      </article>
    );
  }

  return (
    <section className="eo-guide-panel" aria-labelledby="eo-guide-title">
      <header>
        <h2 id="eo-guide-title">Hướng dẫn sử dụng</h2>
        <p>Chọn việc bạn muốn thực hiện để xem từng bước.</p>
      </header>
      {guideId && <p role="status">Không tìm thấy bài hướng dẫn. Bạn có thể chọn một bài bên dưới.</p>}
      <ul className="eo-guide-list">
        {EO_GUIDES.map(({ id, title, summary }) => (
          <li key={id}>
            <Link className="eo-guide-card" to={getEoGuideUrl(id)}>
              <span className="eo-guide-icon"><BookOpen size={19} aria-hidden="true" /></span>
              <span>
                <strong>{title}</strong>
                <span className="eo-guide-summary">{summary}</span>
              </span>
              <ArrowRight className="eo-guide-card-arrow" size={16} aria-hidden="true" />
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
