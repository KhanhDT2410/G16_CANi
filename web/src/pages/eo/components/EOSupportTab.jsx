import { Link, useSearchParams } from 'react-router-dom';
import { FaqPublicList, useFaqs } from '../../../features/faqs';
import { SupportTicketsCenterView } from '../../../features/support-tickets';
import { EoUserGuides, EO_GUIDE_SECTION, getEoGuideUrl } from '../../../features/user-guides';
import EOSupportChatPanel from './EOSupportChatPanel';
import EODisputesPanel from './EODisputesPanel';
import './EOSupportTab.css';

const SECTIONS = [
  { id: 'faq', label: 'Câu hỏi thường gặp', href: '/eo?tab=support' },
  { id: EO_GUIDE_SECTION, label: 'Hướng dẫn sử dụng', href: getEoGuideUrl() },
  { id: 'tickets', label: 'Phiếu hỗ trợ', href: '/eo?tab=support&section=tickets' },
  { id: 'chat', label: 'Chat trực tuyến CSKH', href: '/eo?tab=support&section=chat' },
  { id: 'disputes', label: 'Khiếu nại & Tranh chấp', href: '/eo?tab=support&section=disputes' },
];

export default function EOSupportTab() {
  const [searchParams] = useSearchParams();
  const activeSubTab = SECTIONS.find(({ id }) => id === searchParams.get('section'))?.id ?? 'faq';
  const { publicFaqs, loading, readPublicFaq } = useFaqs('public', 'EVENT_ORGANIZER');

  return (
    <div className="eo-support-container animate-fade-in">
      <nav className="eo-support-nav-bar" aria-label="Trung tâm trợ giúp">
        {SECTIONS.map(({ id, label, href }) => (
          <Link
            key={id}
            to={href}
            className={`eo-support-tab-btn ${activeSubTab === id ? 'active' : ''}`}
            aria-current={activeSubTab === id ? 'page' : undefined}
          >
            {label}
          </Link>
        ))}
      </nav>

      <div className="eo-support-tab-content">
        {activeSubTab === EO_GUIDE_SECTION && <EoUserGuides guideId={searchParams.get('guide')} />}

        {activeSubTab === 'faq' && (
          <FaqPublicList
            publicFaqs={publicFaqs}
            loading={loading}
            onReadFaq={readPublicFaq}
            lockedRole="EVENT_ORGANIZER"
            title="Trung Tâm Trợ Giúp Nhà Tổ Chức Sự Kiện"
            subtitle="Hỏi về cách tạo sự kiện, tuyển người, trả tiền công và quản lý ca"
          />
        )}

        {activeSubTab === 'tickets' && (
          <div className="animate-fade-in-up">
            <SupportTicketsCenterView />
          </div>
        )}

        {activeSubTab === 'chat' && (
          <div className="animate-fade-in-up">
            <EOSupportChatPanel />
          </div>
        )}

        {activeSubTab === 'disputes' && (
          <div className="animate-fade-in-up">
            <EODisputesPanel />
          </div>
        )}
      </div>
    </div>
  );
}
