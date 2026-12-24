import { devPrescriptionOrigin } from '../components/Plano&Treinos/Ajuda/devPrescriptionOrigin';

export const commercialReview = import.meta.env.MODE === 'production' && ['https://www.liveproact.com', 'https://liveproact.com'].includes(location.origin);
export const reviewEnabled = (import.meta.env.MODE === 'piloto' && location.origin === 'http://127.0.0.1:41990') || commercialReview || devPrescriptionOrigin && (location.port === '41880' || location.protocol === 'https:');
export const reviewPath = '/planos/revisao-exercicios';
export const isReviewLink = (path: string) =>
    reviewEnabled && (commercialReview ? [reviewPath] : [reviewPath, '/admin/exercise']).includes(path.toLowerCase().replace(/\/$/, ''));
